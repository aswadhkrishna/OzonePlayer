/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.onboarding.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.onboarding.OnboardingUiState
import moe.rukamori.archivetune.personalization.PreferredArtist
import moe.rukamori.archivetune.ui.screens.onboarding.components.ExpressivePageHeader
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingContentMaxWidth
import moe.rukamori.archivetune.ui.screens.onboarding.components.OnboardingPagePadding
import moe.rukamori.archivetune.ui.screens.personalization.FavouriteArtistsSelectionContent

@Composable
internal fun FavouriteArtistsPage(
    uiState: OnboardingUiState,
    pageIndex: Int,
    onSearchQueryChange: (String) -> Unit,
    onToggleArtist: (PreferredArtist) -> Unit,
    onRetry: () -> Unit,
) {
    val page = uiState.pages[pageIndex]
    val taste = uiState.tasteState

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = OnboardingPagePadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = page.id.name, contentType = "header") {
            ExpressivePageHeader(
                iconResId = page.iconResId,
                titleResId = page.titleResId,
                subtitleResId = page.subtitleResId,
            )
        }

        item(key = "favourite_artists_selector", contentType = "favourite_artists_selector") {
            Box(
                modifier =
                    Modifier
                        .widthIn(max = OnboardingContentMaxWidth)
                        .fillMaxWidth(),
            ) {
                FavouriteArtistsSelectionContent(
                    selectedArtists = taste.preferences.favouriteArtists,
                    suggestedArtists = taste.artistSuggestions,
                    searchQuery = taste.artistSearchQuery,
                    isLoading = taste.isLoadingArtists,
                    isOfflineOrUnavailable = taste.artistsOfflineOrUnavailable,
                    onSearchQueryChange = onSearchQueryChange,
                    onToggleArtist = onToggleArtist,
                    onRetry = onRetry,
                )
            }
        }
    }
}
