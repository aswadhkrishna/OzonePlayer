package moe.rukamori.archivetune.ui.player.player_0.sett

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import moe.rukamori.archivetune.constants.VideoCardAspectModeKey
import moe.rukamori.archivetune.ui.player.player_0.buttons.PlayerAction
import moe.rukamori.archivetune.ui.theme.LocalArchiveTuneFontFamily
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.state.PlayerUiState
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
    val count = if (supportsBeatSyncedArtwork) 8 else 7
    val (sliderStyle, setSliderStyle) = rememberEnumPreference(SliderStyleKey, defaultValue = SliderStyle.Standard)
    val (lyraArtworkEnabled, setLyraArtworkEnabled) = rememberPreference(LyraArtworkEnabledKey, defaultValue = false)
    val (videoCardAspect43, setVideoCardAspect43) = rememberPreference(VideoCardAspectModeKey, defaultValue = false)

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

        SettingsSwitchRow(
            title = stringResource(R.string.stardust_seekbar),
            subtitle = stringResource(R.string.stardust_seekbar_desc),
            checked = sliderStyle == SliderStyle.Stardust,
            onCheckedChange = { enabled ->
                setSliderStyle(if (enabled) SliderStyle.Stardust else SliderStyle.Standard)
            },
            vibrantColor = Color(state.vibrantColor),
            index = 5,
            count = count,
        )

        Spacer(modifier = Modifier.height(SettingsDimensions.SegmentedItemGap))

        SettingsSwitchRow(
            title = stringResource(R.string.video_card_mode_43),
            subtitle = stringResource(R.string.video_card_mode_43_desc),
            checked = videoCardAspect43,
            onCheckedChange = setVideoCardAspect43,
            vibrantColor = Color(state.vibrantColor),
            index = 6,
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
                index = 7,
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
