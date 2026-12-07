/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.personalization

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.personalization.MusicTasteSettingsViewModel
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.screens.settings.OzoneSettingsScaffold
import moe.rukamori.archivetune.ui.screens.settings.playerAwareBottomPadding
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard
import moe.rukamori.archivetune.ui.utils.backToMain

@Composable
fun MusicTasteSettingsScreen(
    navController: NavController,
    viewModel: MusicTasteSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        DefaultDialog(
            onDismiss = { showResetDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.personalization_reset_confirm),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showResetDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        showResetDialog = false
                        viewModel.resetPersonalizationData()
                        Toast.makeText(
                            context,
                            context.getString(R.string.personalization_reset_done),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    OzoneSettingsScaffold(
        title = { Text(stringResource(R.string.personalization_settings_title)) },
        onBackClick = navController::navigateUp,
        onBackLongClick = navController::backToMain,
    ) {
        val colors = LocalOzoneColors.current
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                    .verticalScroll(rememberScrollState())
                    .playerAwareBottomPadding()
                    .padding(horizontal = SettingsDimensions.ScreenHorizontalPadding)
                    .padding(bottom = SettingsDimensions.ScreenBottomPadding),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .ozoneGlassCard(
                            shape = RoundedCornerShape(20.dp),
                            backgroundColor = colors.glassBackground,
                            borderColor = colors.glassBorder,
                            strokeWidth = SettingsDimensions.GlassBorderThickness,
                        )
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.personalization_settings_subtitle),
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.personalization_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionHeader(stringResource(R.string.onboarding_languages_title))
            LanguageSelectionContent(
                selectedCodes = uiState.preferences.selectedLanguageCodes,
                primaryCode = uiState.preferences.primaryLanguageCode,
                notSureSelected = uiState.preferences.languagesSkippedOrNotSure,
                onToggleLanguage = viewModel::onToggleLanguage,
                onSelectPrimaryLanguage = viewModel::onSelectPrimaryLanguage,
                onSelectNotSure = viewModel::onSelectNotSureLanguages,
            )

            SectionHeader(stringResource(R.string.onboarding_moods_genres_title))
            MoodsAndGenresSelectionContent(
                selectedMoodIds = uiState.preferences.moodIds,
                selectedGenreIds = uiState.preferences.genreIds,
                onToggleMood = viewModel::onToggleMood,
                onToggleGenre = viewModel::onToggleGenre,
            )

            SectionHeader(stringResource(R.string.onboarding_eras_title))
            EraSelectionContent(
                selectedEraIds = uiState.preferences.eraIds,
                onToggleEra = viewModel::onToggleEra,
            )

            SectionHeader(stringResource(R.string.onboarding_artists_title))
            FavouriteArtistsSelectionContent(
                selectedArtists = uiState.preferences.favouriteArtists,
                suggestedArtists = uiState.artistSuggestions,
                searchQuery = uiState.artistSearchQuery,
                isLoading = uiState.isLoadingArtists,
                isOfflineOrUnavailable = uiState.artistsOfflineOrUnavailable,
                onSearchQueryChange = viewModel::onArtistSearchQueryChanged,
                onToggleArtist = viewModel::onToggleFavouriteArtist,
                onRetry = viewModel::retryArtistSuggestions,
            )

            Button(
                onClick = {
                    viewModel.markCompleted()
                    Toast.makeText(
                        context,
                        context.getString(R.string.personalization_saved_toast),
                        Toast.LENGTH_SHORT,
                    ).show()
                    navController.navigateUp()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.personalization_save),
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                )
            }

            PreferenceGroup(title = stringResource(R.string.privacy)) {
                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.personalization_reset_title)) },
                        description = stringResource(R.string.personalization_reset_subtitle),
                        icon = { Icon(painterResource(R.drawable.delete_history), null) },
                        onClick = { showResetDialog = true },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontFamily = LocalArchiveTuneFontFamily.current,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
    )
}
