/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.personalization

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.personalization.MusicEraOption
import moe.rukamori.archivetune.personalization.MusicGenreOption
import moe.rukamori.archivetune.personalization.MusicLanguageCatalog
import moe.rukamori.archivetune.personalization.MusicMoodOption
import moe.rukamori.archivetune.personalization.PreferredArtist
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.ozoneClickable
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageSelectionContent(
    selectedCodes: List<String>,
    primaryCode: String?,
    notSureSelected: Boolean,
    onToggleLanguage: (String) -> Unit,
    onSelectPrimaryLanguage: (String) -> Unit,
    onSelectNotSure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            MusicLanguageCatalog.options.forEach { lang ->
                val isSelected = !notSureSelected && lang.code in selectedCodes
                val isPrimary = isSelected && primaryCode == lang.code
                val label =
                    if (lang.nativeName == lang.englishName) {
                        lang.englishName
                    } else {
                        "${lang.englishName} · ${lang.nativeName}"
                    }
                SelectableTasteChip(
                    label = label,
                    selected = isSelected,
                    badge = if (isPrimary) stringResource(R.string.taste_primary_language_label) else null,
                    onClick = { onToggleLanguage(lang.code) },
                )
            }

            SelectableTasteChip(
                label = stringResource(R.string.taste_languages_not_sure),
                selected = notSureSelected,
                badge = null,
                onClick = onSelectNotSure,
            )
        }

        if (!notSureSelected && selectedCodes.isNotEmpty()) {
            val colors = LocalOzoneColors.current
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.taste_primary_language_label),
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.taste_primary_language_hint),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    selectedCodes.forEach { code ->
                        val isPrimary = primaryCode == code
                        SelectableTasteChip(
                            label = MusicLanguageCatalog.displayNameFor(code),
                            selected = isPrimary,
                            badge = null,
                            onClick = { onSelectPrimaryLanguage(code) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodsAndGenresSelectionContent(
    selectedMoodIds: List<String>,
    selectedGenreIds: List<String>,
    onToggleMood: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.taste_moods_section),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MusicMoodOption.entries.forEach { mood ->
                    SelectableTasteChip(
                        label = stringResource(mood.labelResId),
                        selected = mood.id in selectedMoodIds,
                        badge = null,
                        onClick = { onToggleMood(mood.id) },
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.taste_genres_section),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MusicGenreOption.entries.forEach { genre ->
                    SelectableTasteChip(
                        label = stringResource(genre.labelResId),
                        selected = genre.id in selectedGenreIds,
                        badge = null,
                        onClick = { onToggleGenre(genre.id) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EraSelectionContent(
    selectedEraIds: List<String>,
    onToggleEra: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.taste_eras_section),
            style = MaterialTheme.typography.titleSmall,
            fontFamily = LocalArchiveTuneFontFamily.current,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            MusicEraOption.entries.forEach { era ->
                SelectableTasteChip(
                    label = stringResource(era.labelResId),
                    selected = era.id in selectedEraIds,
                    badge = null,
                    onClick = { onToggleEra(era.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FavouriteArtistsSelectionContent(
    selectedArtists: List<PreferredArtist>,
    suggestedArtists: List<PreferredArtist>,
    searchQuery: String,
    isLoading: Boolean,
    isOfflineOrUnavailable: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onToggleArtist: (PreferredArtist) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIds = selectedArtists.map { it.id }.toSet()
    val colors = LocalOzoneColors.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = stringResource(R.string.taste_artists_search_hint),
                    fontFamily = LocalArchiveTuneFontFamily.current,
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = stringResource(R.string.clear),
                        modifier =
                            Modifier
                                .size(20.dp)
                                .ozoneClickable { onSearchQueryChange("") },
                    )
                }
            },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = colors.glassBorder,
                focusedContainerColor = colors.glassBackground,
                unfocusedContainerColor = colors.glassBackground,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = stringResource(R.string.taste_artists_preference_note),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = LocalArchiveTuneFontFamily.current,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (selectedArtists.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.taste_artists_selected_count, selectedArtists.size),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    selectedArtists.forEach { artist ->
                        SelectableTasteChip(
                            label = artist.name,
                            selected = true,
                            badge = null,
                            onClick = { onToggleArtist(artist) },
                        )
                    }
                }
            }
        }

        when {
            isLoading && suggestedArtists.isEmpty() -> {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.taste_artists_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            suggestedArtists.isEmpty() -> {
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text =
                            stringResource(
                                if (isOfflineOrUnavailable) R.string.taste_artists_offline else R.string.taste_artists_empty,
                            ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = onRetry,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.taste_artists_retry))
                    }
                }
            }

            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestedArtists.forEach { artist ->
                        val isSelected = artist.id in selectedIds
                        ArtistSuggestionRow(
                            artist = artist,
                            selected = isSelected,
                            onClick = { onToggleArtist(artist) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistSuggestionRow(
    artist: PreferredArtist,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalOzoneColors.current
    val bgColor =
        if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            colors.glassBackground
        }
    val borderColor =
        if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            colors.glassBorder
        }
    val stateLabel = if (selected) "Selected" else "Not selected"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics {
                    role = Role.Checkbox
                    this.selected = selected
                    stateDescription = stateLabel
                }
                .ozoneClickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!artist.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = artist.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape),
                )
            } else {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.artist),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = LocalArchiveTuneFontFamily.current,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (artist.provider == PreferredArtist.PROVIDER_LOCAL) {
                    Text(
                        text = stringResource(R.string.taste_artists_local_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Icon(
                painter = painterResource(if (selected) R.drawable.check else R.drawable.artist),
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun SelectableTasteChip(
    label: String,
    selected: Boolean,
    badge: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOzoneColors.current
    val bgColor =
        if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            colors.glassBackground
        }
    val textColor =
        if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onBackground
        }
    val borderColor =
        if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            colors.glassBorder
        }
    val stateLabel = if (selected) "Selected" else "Not selected"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .semantics {
                    role = Role.Checkbox
                    this.selected = selected
                    stateDescription = stateLabel
                }
                .ozoneClickable(pressedScale = 0.96f, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontFamily = LocalArchiveTuneFontFamily.current,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
            )
            if (!badge.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
