/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.personalization

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.ArtistItem
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ArtistSuggestionsResult(
    val artists: List<PreferredArtist>,
    val isOfflineOrUnavailable: Boolean,
)

interface ArtistCatalogSearchClient {
    suspend fun searchArtists(query: String): Result<List<PreferredArtist>>
}

class YouTubeArtistCatalogSearchClient @Inject constructor() : ArtistCatalogSearchClient {
    override suspend fun searchArtists(query: String): Result<List<PreferredArtist>> =
        YouTube.search(
            query = query,
            filter = YouTube.SearchFilter.FILTER_ARTIST,
            useAccountContext = false,
        ).map { page ->
            page.items
                .filterIsInstance<ArtistItem>()
                .map { item ->
                    PreferredArtist(
                        id = item.id,
                        name = item.title,
                        thumbnailUrl = item.thumbnail,
                        provider = PreferredArtist.PROVIDER_YOUTUBE,
                    )
                }
        }
}

/**
 * Fetches dynamic artist suggestions tailored to the user's selected languages,
 * styles/genres, and eras, plus search queries and local library fallback.
 */
@Singleton
class ArtistSuggestionsRepository(
    private val searchClient: ArtistCatalogSearchClient,
    private val localArtistsProvider: suspend () -> List<PreferredArtist>,
) {
    @Inject
    constructor(
        database: MusicDatabase,
    ) : this(
        searchClient = YouTubeArtistCatalogSearchClient(),
        localArtistsProvider = {
            try {
                database.allArtistsByPlayTime().first()
                    .filter { it.artist.blockedAt == null }
                    .map { artist ->
                        PreferredArtist(
                            id = artist.id,
                            name = artist.artist.name,
                            thumbnailUrl = artist.artist.thumbnailUrl,
                            provider = if (artist.artist.isLocal) PreferredArtist.PROVIDER_LOCAL else PreferredArtist.PROVIDER_YOUTUBE,
                        )
                    }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
        },
    )

    suspend fun loadSuggestions(
        languageCodes: List<String>,
        genreIds: List<String>,
        eraIds: List<String>,
        searchQuery: String = "",
    ): ArtistSuggestionsResult =
        withContext(Dispatchers.IO) {
            val cleanQuery = searchQuery.trim()
            val localArtists =
                try {
                    localArtistsProvider()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    emptyList()
                }

            if (cleanQuery.isNotEmpty()) {
                val remoteResult =
                    try {
                        searchClient.searchArtists(cleanQuery)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                val remoteArtists = remoteResult.getOrNull().orEmpty()
                val matchingLocal = localArtists.filter {
                    it.name.contains(cleanQuery, ignoreCase = true)
                }
                val merged = deduplicateArtists(remoteArtists + matchingLocal).take(MAX_SUGGESTIONS)
                val failed = remoteResult.isFailure
                return@withContext ArtistSuggestionsResult(
                    artists = merged,
                    isOfflineOrUnavailable = failed && merged.isEmpty(),
                )
            }

            val queries = buildSuggestionQueries(languageCodes, genreIds, eraIds)
            val remoteResultsWithStatus = coroutineScope {
                queries.map { query ->
                    async {
                        val result = try {
                            searchClient.searchArtists(query)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }
                        val langHint = languageCodes.firstOrNull { code ->
                            query.contains(MusicLanguageCatalog.queryKeywordFor(code), ignoreCase = true)
                        }
                        val artists = result.getOrNull().orEmpty().map { artist ->
                            if (langHint != null && artist.languageHint == null) {
                                artist.copy(languageHint = langHint)
                            } else {
                                artist
                            }
                        }
                        result.isSuccess to artists
                    }
                }.awaitAll()
            }
            val anySuccess = remoteResultsWithStatus.any { it.first }
            val remoteResults = remoteResultsWithStatus.flatMap { it.second }

            val merged = deduplicateArtists(remoteResults + localArtists).take(MAX_SUGGESTIONS)
            ArtistSuggestionsResult(
                artists = merged,
                isOfflineOrUnavailable = !anySuccess && merged.isEmpty(),
            )
        }

    fun buildSuggestionQueries(
        languageCodes: List<String>,
        genreIds: List<String>,
        eraIds: List<String>,
    ): List<String> {
        val cleanLangs = languageCodes.mapNotNull { MusicLanguageCatalog.normalizeCode(it) }.distinct()
        val genreKeyword = genreIds.firstNotNullOfOrNull { MusicGenreOption.fromId(it)?.keywordTokens?.firstOrNull() }
        val eraKeyword = eraIds
            .mapNotNull { MusicEraOption.fromId(it) }
            .firstOrNull { it != MusicEraOption.NO_PREFERENCE }
            ?.let { era ->
                when (era) {
                    MusicEraOption.ERA_1980S -> "1980s"
                    MusicEraOption.ERA_1990S -> "1990s"
                    MusicEraOption.ERA_2000S -> "2000s"
                    MusicEraOption.ERA_2010S -> "2010s"
                    MusicEraOption.MODERN -> "2024"
                    MusicEraOption.NO_PREFERENCE -> null
                }
            }

        val queries = mutableListOf<String>()
        if (cleanLangs.isNotEmpty()) {
            cleanLangs.take(3).forEachIndexed { index, code ->
                val langWord = MusicLanguageCatalog.queryKeywordFor(code)
                val q = buildString {
                    if (index == 0 && eraKeyword != null) {
                        append(eraKeyword).append(' ')
                    }
                    append(langWord).append(' ')
                    if (index == 0 && genreKeyword != null) {
                        append(genreKeyword).append(' ')
                    }
                    append("music artists singers")
                }.trim()
                queries.add(q)
            }
        } else {
            if (genreKeyword != null && eraKeyword != null) {
                queries.add("$eraKeyword $genreKeyword singers artists")
            } else if (genreKeyword != null) {
                queries.add("$genreKeyword music artists")
            } else if (eraKeyword != null) {
                queries.add("$eraKeyword music artists")
            }
            queries.add("popular music artists")
            queries.add("indie singers")
        }
        return queries.distinct().take(MAX_QUERIES)
    }

    private fun deduplicateArtists(artists: List<PreferredArtist>): List<PreferredArtist> {
        val seenIds = mutableSetOf<String>()
        val seenNames = mutableSetOf<String>()
        return artists.filter { artist ->
            val cleanId = artist.id.trim()
            val cleanName = artist.name.trim().lowercase(Locale.ROOT)
            cleanId.isNotEmpty() &&
                cleanName.isNotEmpty() &&
                seenIds.add(cleanId) &&
                seenNames.add(cleanName)
        }
    }

    private companion object {
        const val MAX_QUERIES = 3
        const val MAX_SUGGESTIONS = 24
    }
}
