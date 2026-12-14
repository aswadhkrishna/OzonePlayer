/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.constants.ShowNowPlayingMiniLyricsKey
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.ListPreference
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.settings.OzoneUi
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
internal fun LyricsTextSizeDialog(
    initialTextSize: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var tempTextSize by remember { mutableFloatStateOf(initialTextSize) }

    DefaultDialog(
        onDismiss = {
            tempTextSize = initialTextSize
            onDismiss()
        },
        buttons = {
            TextButton(
                onClick = { tempTextSize = LyricsContract.RESET_TEXT_SIZE },
                colors = ButtonDefaults.textButtonColors(contentColor = OzoneUi.TextSecondary),
            ) {
                Text(stringResource(R.string.reset), color = OzoneUi.TextSecondary)
            }

            Spacer(modifier = Modifier.weight(1f))

            TextButton(
                onClick = {
                    tempTextSize = initialTextSize
                    onDismiss()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = OzoneUi.TextSecondary),
            ) {
                Text(stringResource(android.R.string.cancel), color = OzoneUi.TextSecondary)
            }
            Button(
                onClick = {
                    onConfirm(tempTextSize)
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = OzoneUi.Lime,
                    contentColor = OzoneUi.Bg,
                ),
            ) {
                Text(
                    text = stringResource(android.R.string.ok),
                    fontWeight = FontWeight.Bold,
                    color = OzoneUi.Bg,
                )
            }
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.lyrics_text_size),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = OzoneUi.TextPrimary,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            Text(
                text = "${tempTextSize.roundToInt()} sp",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OzoneUi.Lime,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            Slider(
                value = tempTextSize,
                onValueChange = { tempTextSize = it },
                valueRange = 16f..36f,
                steps = 19,
                colors = SliderDefaults.colors(
                    thumbColor = OzoneUi.Lime,
                    activeTrackColor = OzoneUi.Lime,
                    inactiveTrackColor = OzoneUi.TrackInactive,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun LyricsLineSpacingDialog(
    initialLineSpacing: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var tempLineSpacing by remember { mutableFloatStateOf(initialLineSpacing) }

    DefaultDialog(
        onDismiss = {
            tempLineSpacing = initialLineSpacing
            onDismiss()
        },
        buttons = {
            TextButton(
                onClick = { tempLineSpacing = LyricsContract.RESET_LINE_SPACING },
                colors = ButtonDefaults.textButtonColors(contentColor = OzoneUi.TextSecondary),
            ) {
                Text(stringResource(R.string.reset), color = OzoneUi.TextSecondary)
            }

            Spacer(modifier = Modifier.weight(1f))

            TextButton(
                onClick = {
                    tempLineSpacing = initialLineSpacing
                    onDismiss()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = OzoneUi.TextSecondary),
            ) {
                Text(stringResource(android.R.string.cancel), color = OzoneUi.TextSecondary)
            }
            Button(
                onClick = {
                    onConfirm(tempLineSpacing)
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = OzoneUi.Lime,
                    contentColor = OzoneUi.Bg,
                ),
            ) {
                Text(
                    text = stringResource(android.R.string.ok),
                    fontWeight = FontWeight.Bold,
                    color = OzoneUi.Bg,
                )
            }
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.lyrics_line_spacing),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = OzoneUi.TextPrimary,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            Text(
                text = "${String.format("%.1f", tempLineSpacing)}x",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OzoneUi.Lime,
                modifier = Modifier.padding(bottom = 16.dp),
            )

            Slider(
                value = tempLineSpacing,
                onValueChange = { tempLineSpacing = it },
                valueRange = 1.0f..2.0f,
                steps = 19,
                colors = SliderDefaults.colors(
                    thumbColor = OzoneUi.Lime,
                    activeTrackColor = OzoneUi.Lime,
                    inactiveTrackColor = OzoneUi.TrackInactive,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun LyricsDisplaySection(
    lyricsClick: Boolean,
    onLyricsClickChange: (Boolean) -> Unit,
    lyricsScroll: Boolean,
    onLyricsScrollChange: (Boolean) -> Unit,
    lyricsLineBlur: Boolean,
    onLyricsLineBlurChange: (Boolean) -> Unit,
    lyricsTextSize: Float,
    lyricsLineSpacing: Float,
    onOpenTextSizeDialog: () -> Unit,
    onOpenLineSpacingDialog: () -> Unit,
    onOpenLockScreenLyrics: () -> Unit,
) {
    val (lyricsStyle, onLyricsStyleChange) =
        rememberEnumPreference(
            key = LyricsAnimationStyleKey,
            defaultValue = LyricsAnimationStyle.LETTER_MOTION,
        )
    val (showNowPlayingMiniLyrics, onShowNowPlayingMiniLyricsChange) =
        rememberPreference(
            key = ShowNowPlayingMiniLyricsKey,
            defaultValue = true,
        )

    PreferenceGroup(title = stringResource(R.string.display)) {
        item {
            ListPreference(
                title = { Text(stringResource(R.string.lyrics_style_title), color = OzoneUi.TextPrimary) },
                icon = { Icon(painterResource(R.drawable.lyrics), contentDescription = null, tint = OzoneUi.TextSecondary) },
                selectedValue = lyricsStyle,
                values =
                    listOf(
                        LyricsAnimationStyle.LETTER_MOTION,
                        LyricsAnimationStyle.FLOW,
                        LyricsAnimationStyle.HALO,
                        LyricsAnimationStyle.APPLE,
                        LyricsAnimationStyle.GLOW,
                        LyricsAnimationStyle.NONE,
                        LyricsAnimationStyle.BOOK_HIGHLIGHT,
                        LyricsAnimationStyle.Z_AXIS_TUNNEL,
                        LyricsAnimationStyle.OLED_AMBIENT_AURA,
                        LyricsAnimationStyle.ACID_POP_DUOTONE,
                        LyricsAnimationStyle.EDITORIAL_SWISS,
                        LyricsAnimationStyle.TYPE_GARDEN,
                    ),
                valueText = { style ->
                    when (style) {
                        LyricsAnimationStyle.LETTER_MOTION -> stringResource(R.string.lyrics_style_letter_motion)
                        LyricsAnimationStyle.FLOW -> stringResource(R.string.lyrics_style_flow)
                        LyricsAnimationStyle.HALO -> stringResource(R.string.lyrics_style_halo)
                        LyricsAnimationStyle.APPLE -> stringResource(R.string.lyrics_style_apple)
                        LyricsAnimationStyle.GLOW -> stringResource(R.string.lyrics_style_glow)
                        LyricsAnimationStyle.BOOK_HIGHLIGHT -> stringResource(R.string.lyrics_style_book_highlight)
                        LyricsAnimationStyle.Z_AXIS_TUNNEL -> stringResource(R.string.lyrics_style_zaxis_tunnel)
                        LyricsAnimationStyle.OLED_AMBIENT_AURA -> stringResource(R.string.lyrics_style_oled_ambient_aura)
                        LyricsAnimationStyle.ACID_POP_DUOTONE -> stringResource(R.string.lyrics_style_acid_pop_duotone)
                        LyricsAnimationStyle.EDITORIAL_SWISS -> stringResource(R.string.lyrics_style_editorial_swiss)
                        LyricsAnimationStyle.TYPE_GARDEN -> stringResource(R.string.lyrics_style_type_garden)
                        else -> stringResource(R.string.lyrics_style_classic)
                    }
                },
                onValueSelected = onLyricsStyleChange,
            )
        }

        item {
            PreferenceEntry(
                title = { Text(stringResource(R.string.lock_screen_lyrics_title), color = OzoneUi.TextPrimary) },
                description = stringResource(R.string.lock_screen_lyrics_subtitle),
                icon = { Icon(painterResource(R.drawable.lock), contentDescription = null, tint = OzoneUi.TextSecondary) },
                onClick = onOpenLockScreenLyrics,
            )
        }

        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.now_playing_mini_lyrics), color = OzoneUi.TextPrimary) },
                description = stringResource(R.string.now_playing_mini_lyrics_desc),
                icon = { Icon(painterResource(R.drawable.lyrics), contentDescription = null, tint = OzoneUi.TextSecondary) },
                checked = showNowPlayingMiniLyrics,
                onCheckedChange = onShowNowPlayingMiniLyricsChange,
            )
        }

        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.lyrics_click_change), color = OzoneUi.TextPrimary) },
                icon = { Icon(painterResource(R.drawable.lyrics), contentDescription = null, tint = OzoneUi.TextSecondary) },
                checked = lyricsClick,
                onCheckedChange = onLyricsClickChange,
            )
        }

        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.lyrics_auto_scroll), color = OzoneUi.TextPrimary) },
                icon = { Icon(painterResource(R.drawable.lyrics), contentDescription = null, tint = OzoneUi.TextSecondary) },
                checked = lyricsScroll,
                onCheckedChange = onLyricsScrollChange,
            )
        }

        item {
            SwitchPreference(
                title = { Text(stringResource(R.string.lyrics_line_blur), color = OzoneUi.TextPrimary) },
                icon = { Icon(painterResource(R.drawable.lyrics), contentDescription = null, tint = OzoneUi.TextSecondary) },
                checked = lyricsLineBlur,
                onCheckedChange = onLyricsLineBlurChange,
            )
        }

        item {
            PreferenceEntry(
                title = { Text(stringResource(R.string.lyrics_text_size), color = OzoneUi.TextPrimary) },
                description = "${lyricsTextSize.roundToInt()} sp",
                icon = { Icon(painterResource(R.drawable.text_fields), contentDescription = null, tint = OzoneUi.TextSecondary) },
                onClick = onOpenTextSizeDialog,
            )
        }

        item {
            PreferenceEntry(
                title = { Text(stringResource(R.string.lyrics_line_spacing), color = OzoneUi.TextPrimary) },
                description = "${String.format("%.1f", lyricsLineSpacing)}x",
                icon = { Icon(painterResource(R.drawable.text_fields), contentDescription = null, tint = OzoneUi.TextSecondary) },
                onClick = onOpenLineSpacingDialog,
            )
        }
    }
}

