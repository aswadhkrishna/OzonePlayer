/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.player.lyrics_0.menu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LyricsAnimationStyle
import moe.rukamori.archivetune.constants.LyricsAnimationStyleKey
import moe.rukamori.archivetune.ui.player.player_0.sett.SettingsMenuRow
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.utils.rememberEnumPreference

private data class LyricsStyleOptionItem(
    val style: LyricsAnimationStyle,
    val titleResId: Int,
    val descResId: Int,
)

private val LyricsStyleOptions =
    listOf(
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.LETTER_MOTION,
            titleResId = R.string.lyrics_style_letter_motion,
            descResId = R.string.lyrics_style_letter_motion_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.FLOW,
            titleResId = R.string.lyrics_style_flow,
            descResId = R.string.lyrics_style_flow_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.HALO,
            titleResId = R.string.lyrics_style_halo,
            descResId = R.string.lyrics_style_halo_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.APPLE,
            titleResId = R.string.lyrics_style_apple,
            descResId = R.string.lyrics_style_apple_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.GLOW,
            titleResId = R.string.lyrics_style_glow,
            descResId = R.string.lyrics_style_glow_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.NONE,
            titleResId = R.string.lyrics_style_classic,
            descResId = R.string.lyrics_style_classic_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.BOOK_HIGHLIGHT,
            titleResId = R.string.lyrics_style_book_highlight,
            descResId = R.string.lyrics_style_book_highlight_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.Z_AXIS_TUNNEL,
            titleResId = R.string.lyrics_style_zaxis_tunnel,
            descResId = R.string.lyrics_style_zaxis_tunnel_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.OLED_AMBIENT_AURA,
            titleResId = R.string.lyrics_style_oled_ambient_aura,
            descResId = R.string.lyrics_style_oled_ambient_aura_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.ACID_POP_DUOTONE,
            titleResId = R.string.lyrics_style_acid_pop_duotone,
            descResId = R.string.lyrics_style_acid_pop_duotone_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.EDITORIAL_SWISS,
            titleResId = R.string.lyrics_style_editorial_swiss,
            descResId = R.string.lyrics_style_editorial_swiss_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.TYPE_GARDEN,
            titleResId = R.string.lyrics_style_type_garden,
            descResId = R.string.lyrics_style_type_garden_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.SAKURA_GARDEN,
            titleResId = R.string.lyrics_style_sakura_garden,
            descResId = R.string.lyrics_style_sakura_garden_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.CONSTELLATION,
            titleResId = R.string.lyrics_style_constellation,
            descResId = R.string.lyrics_style_constellation_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.KINETIC_3D,
            titleResId = R.string.lyrics_style_kinetic_3d,
            descResId = R.string.lyrics_style_kinetic_3d_desc,
        ),
        LyricsStyleOptionItem(
            style = LyricsAnimationStyle.POLARITY_CUT,
            titleResId = R.string.lyrics_style_polarity_cut,
            descResId = R.string.lyrics_style_polarity_cut_desc,
        ),
    )

@Composable
internal fun LyricsMenuStyle(
    onBack: () -> Unit,
) {
    val font = LocalArchiveTuneFontFamily.current
    val (currentStyle, setStyle) =
        rememberEnumPreference(
            key = LyricsAnimationStyleKey,
            defaultValue = LyricsAnimationStyle.LETTER_MOTION,
        )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.lyrics_style_title),
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = font,
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
            )

            TextButton(onClick = onBack) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = font,
                )
            }
        }

        LyricsStyleOptions.forEachIndexed { index, option ->
            val selected = currentStyle == option.style
            SettingsMenuRow(
                title = stringResource(option.titleResId),
                subtitle = stringResource(option.descResId),
                iconResId = if (selected) R.drawable.check else R.drawable.lyrics,
                onClick = {
                    setStyle(option.style)
                    onBack()
                },
                index = index,
                count = LyricsStyleOptions.size,
            )
            if (index < LyricsStyleOptions.lastIndex) {
                Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))
            }
        }
    }
}
