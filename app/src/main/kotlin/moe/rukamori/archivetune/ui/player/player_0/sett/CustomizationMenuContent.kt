package moe.rukamori.archivetune.ui.player.player_0.sett

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LyraArtworkEnabledKey
import moe.rukamori.archivetune.constants.SliderStyle
import moe.rukamori.archivetune.constants.SliderStyleKey
import moe.rukamori.archivetune.ui.player.player_0.HanabiraWaveSeekBar
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.theme.LocalOzoneColors
import moe.rukamori.archivetune.ui.theme.ozoneCombinedClickable
import moe.rukamori.archivetune.ui.theme.ozoneGlassCard
import moe.rukamori.archivetune.ui.theme.ozoneSegmentPosition
import moe.rukamori.archivetune.utils.rememberEnumPreference
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
fun CustomizationMenuContent(
    state: PlayerUiState,
    onBackgroundStyleChanged: (Boolean) -> Unit,
    onImmersiveChanged: (Boolean) -> Unit,
    onAction: (PlayerAction) -> Unit
) {
    val supportsBeatSyncedArtwork = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val count = if (supportsBeatSyncedArtwork) 7 else 6
    val (sliderStyle, setSliderStyle) = rememberEnumPreference(SliderStyleKey, defaultValue = SliderStyle.Standard)
    val (lyraArtworkEnabled, setLyraArtworkEnabled) = rememberPreference(LyraArtworkEnabledKey, defaultValue = false)

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.customization),
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = LocalArchiveTuneFontFamily.current,
            modifier = Modifier.padding(start = 4.dp, bottom = 16.dp)
        )

        SettingsSwitchRow(
            title = stringResource(R.string.theme),
            subtitle = if (state.isBlurBackgroundEnabled) {
                stringResource(R.string.theme_blur_desc)
            } else {
                stringResource(R.string.theme_gradient_desc)
            },
            checked = state.isBlurBackgroundEnabled,
            onCheckedChange = onBackgroundStyleChanged,
            vibrantColor = Color(state.vibrantColor),
            index = 0,
            count = count,
        )

        Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

        SettingsSwitchRow(
            title = stringResource(id = R.string.immersive_mode),
            subtitle = if (state.isImmersiveEnabled) {
                stringResource(R.string.theme_immersive_desc)
            } else {
                stringResource(R.string.theme_standard_desc)
            },
            checked = state.isImmersiveEnabled,
            onCheckedChange = onImmersiveChanged,
            vibrantColor = Color(state.vibrantColor),
            index = 1,
            count = count,
        )

        Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

        SettingsSwitchRow(
            title = stringResource(R.string.codec_info),
            subtitle = stringResource(R.string.codec_info_desc),
            checked = state.showCodecInfo,
            onCheckedChange = { onAction(PlayerAction.ToggleCodecInfo) },
            vibrantColor = Color(state.vibrantColor),
            index = 2,
            count = count,
        )

        Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

        SettingsSwitchRow(
            title = stringResource(R.string.ambient_glow),
            subtitle = stringResource(R.string.ambient_glow_desc),
            checked = state.isAlbumCoverGlowEnabled,
            onCheckedChange = { onAction(PlayerAction.ToggleAlbumCoverGlow) },
            vibrantColor = Color(state.vibrantColor),
            index = 3,
            count = count,
        )

        Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

        SettingsSwitchRow(
            title = stringResource(R.string.waveform_seekbar),
            subtitle = stringResource(R.string.waveform_seekbar_desc),
            checked = sliderStyle == SliderStyle.Waveform,
            onCheckedChange = { enabled ->
                setSliderStyle(if (enabled) SliderStyle.Waveform else SliderStyle.Standard)
            },
            vibrantColor = Color(state.vibrantColor),
            index = 4,
            count = count,
        )

        Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

        HanabiraWaveStyleRow(
            checked = sliderStyle == SliderStyle.HANABIRA_WAVE,
            onCheckedChange = { enabled ->
                setSliderStyle(if (enabled) SliderStyle.HANABIRA_WAVE else SliderStyle.Standard)
            },
            vibrantColor = Color(state.vibrantColor),
            index = 5,
            count = count,
        )

        if (supportsBeatSyncedArtwork) {
            Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

            SettingsSwitchRow(
                title = stringResource(R.string.lyra_artwork_motion),
                subtitle = stringResource(R.string.lyra_artwork_motion_desc),
                checked = lyraArtworkEnabled,
                onCheckedChange = setLyraArtworkEnabled,
                vibrantColor = Color(state.vibrantColor),
                index = 6,
                count = count,
            )
        }

        Text(
            text = stringResource(R.string.more_visual_effects_coming_soon),
            color = Color.White.copy(alpha = SettingsDimensions.OzoneRowSubtitleAlpha),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp)
        )
    }
}

@Composable
private fun HanabiraWaveStyleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    vibrantColor: Color,
    index: Int,
    count: Int,
) {
    val shape = remember(index, count) {
        val large = SettingsDimensions.SegmentedCornerLarge
        val small = SettingsDimensions.SegmentedCornerSmall
        when {
            count <= 1 -> RoundedCornerShape(large)
            index == 0 -> RoundedCornerShape(topStart = large, topEnd = large, bottomEnd = small, bottomStart = small)
            index == count - 1 -> RoundedCornerShape(topStart = small, topEnd = small, bottomEnd = large, bottomStart = large)
            else -> RoundedCornerShape(small)
        }
    }
    val position = remember(index, count) { ozoneSegmentPosition(index, count) }
    val colors = LocalOzoneColors.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .ozoneCombinedClickable(onClick = { onCheckedChange(!checked) })
            .ozoneGlassCard(
                shape = shape,
                backgroundColor = colors.glassBackground,
                borderColor = colors.glassBorder,
                strokeWidth = SettingsDimensions.GlassBorderThickness,
                position = position,
            )
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.hanabira_wave_seekbar),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.hanabira_wave_seekbar_desc),
                        color = Color.White.copy(alpha = SettingsDimensions.OzoneRowSubtitleAlpha),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontFamily = LocalArchiveTuneFontFamily.current,
                    )
                }
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF161616),
                        checkedTrackColor = vibrantColor,
                        uncheckedTrackColor = Color.DarkGray,
                    ),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            HanabiraWaveSeekBar(
                value = 0.68f,
                valueRange = 0f..1f,
                onValueChange = {},
                isPlaying = true,
                enabled = false,
                artworkAccentColor = vibrantColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
