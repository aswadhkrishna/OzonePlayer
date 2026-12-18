/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.playback.EqCapabilities
import moe.rukamori.archivetune.playback.PlayerConnection
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun EqualizerDialogContent(
    eqEnabled: Boolean,
    selectedProfileId: String,
    currentProfileTitle: String,
    currentProfileSupportingText: String,
    caps: EqCapabilities,
    bandCount: Int,
    bandLevelsMb: List<Int>,
    minMb: Int,
    maxMb: Int,
    preampDb: Float,
    toneBassDb: Float,
    toneTrebleDb: Float,
    balance: Float,
    clarityEnabled: Boolean,
    systemEffectsPassthrough: Boolean,
    bassBoostEnabled: Boolean,
    bassBoostStrengthLocal: Int,
    playerConnection: PlayerConnection,
    onEnabledChange: (Boolean) -> Unit,
    onOpenSystemEqualizer: () -> Unit,
    onSelectProfileId: (String) -> Unit,
    onShowManageProfiles: () -> Unit,
    onShowSaveProfile: () -> Unit,
    onImportClick: () -> Unit,
    onResetBands: () -> Unit,
    onBandLevelsChange: (List<Int>) -> Unit,
    onBandLevelsChangeFinished: () -> Unit,
    onPreampChange: (Float) -> Unit,
    onPreampFinished: (Float) -> Unit,
    onToneBassChange: (Float) -> Unit,
    onToneBassFinished: (Float) -> Unit,
    onToneTrebleChange: (Float) -> Unit,
    onToneTrebleFinished: (Float) -> Unit,
    onBalanceChange: (Float) -> Unit,
    onBalanceFinished: (Float) -> Unit,
    onClarityChange: (Boolean) -> Unit,
    onSystemEffectsPassthroughChange: (Boolean) -> Unit,
    onBassBoostEnabledChange: (Boolean) -> Unit,
    onBassBoostStrengthChange: (Int) -> Unit,
    onBassBoostFinished: (Int) -> Unit,
    volumeBoostPercent: Float,
    isBitPerfectActive: Boolean,
    isRustDspFallback: Boolean,
    onVolumeBoostChange: (Float) -> Unit,
    onVolumeBoostFinished: () -> Unit,
    onVolumeBoostReset: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        EqActivateRow(
            enabled = eqEnabled,
            onEnabledChange = onEnabledChange,
        )

        EqHeroCard(
            enabled = eqEnabled && !systemEffectsPassthrough,
            profileTitle = currentProfileTitle,
            profileSubtitle = currentProfileSupportingText,
            onOpenSystemEqualizer = onOpenSystemEqualizer,
        )

        EqualizerPresetsSection(
            caps = caps,
            selectedProfileId = selectedProfileId,
            playerConnection = playerConnection,
            onSelectProfileId = onSelectProfileId,
        )

        EqualizerProfilesSection(
            currentProfileTitle = currentProfileTitle,
            eqEnabled = eqEnabled,
            onShowManageProfiles = onShowManageProfiles,
            onShowSaveProfile = onShowSaveProfile,
            onImportClick = onImportClick,
        )

        EqualizerBandsSection(
            caps = caps,
            bandCount = bandCount,
            bandLevelsMb = bandLevelsMb,
            minMb = minMb,
            maxMb = maxMb,
            eqEnabled = eqEnabled,
            passthroughActive = systemEffectsPassthrough,
            toneBassDb = toneBassDb,
            toneTrebleDb = toneTrebleDb,
            clarityEnabled = clarityEnabled,
            bassBoostStrength = if (bassBoostEnabled) bassBoostStrengthLocal else 0,
            onResetBands = onResetBands,
            onBandLevelsChange = onBandLevelsChange,
            onBandLevelsChangeFinished = onBandLevelsChangeFinished,
        )

        VolumeBoostSection(
            volumeBoostPercent = volumeBoostPercent,
            isBitPerfectActive = isBitPerfectActive,
            isRustDspFallback = isRustDspFallback,
            onVolumeBoostChange = onVolumeBoostChange,
            onVolumeBoostFinished = onVolumeBoostFinished,
            onVolumeBoostReset = onVolumeBoostReset,
        )

        EqualizerEffectsSections(
            preampDb = preampDb,
            toneBassDb = toneBassDb,
            toneTrebleDb = toneTrebleDb,
            balance = balance,
            clarityEnabled = clarityEnabled,
            systemEffectsPassthrough = systemEffectsPassthrough,
            bassBoostEnabled = bassBoostEnabled,
            bassBoostStrengthLocal = bassBoostStrengthLocal,
            onPreampChange = onPreampChange,
            onPreampFinished = onPreampFinished,
            onToneBassChange = onToneBassChange,
            onToneBassFinished = onToneBassFinished,
            onToneTrebleChange = onToneTrebleChange,
            onToneTrebleFinished = onToneTrebleFinished,
            onBalanceChange = onBalanceChange,
            onBalanceFinished = onBalanceFinished,
            onClarityChange = onClarityChange,
            onSystemEffectsPassthroughChange = onSystemEffectsPassthroughChange,
            onBassBoostEnabledChange = onBassBoostEnabledChange,
            onBassBoostStrengthChange = onBassBoostStrengthChange,
            onBassBoostFinished = onBassBoostFinished,
        )
    }
}

@Composable
private fun VolumeBoostSection(
    volumeBoostPercent: Float,
    isBitPerfectActive: Boolean,
    isRustDspFallback: Boolean,
    onVolumeBoostChange: (Float) -> Unit,
    onVolumeBoostFinished: () -> Unit,
    onVolumeBoostReset: () -> Unit,
) {
    val pct = volumeBoostPercent.coerceIn(100f, 200f).roundToInt()
    val boostDb = ((pct - 100) / 100f) * 15f
    val sliderEnabled = !isBitPerfectActive && !isRustDspFallback
    val accentColor = when {
        !sliderEnabled -> MaterialTheme.colorScheme.outline
        pct >= 176 -> Color(0xFFF87171)
        pct >= 151 -> Color(0xFFFBBF24)
        else -> MaterialTheme.colorScheme.primary
    }
    val pillLabel = if (pct > 100) {
        String.format(Locale.US, "%d%% (+%.1f dB)", pct, boostDb)
    } else {
        "100%"
    }
    val safetyCaption = when {
        isBitPerfectActive -> "Bypassed in Bit-Perfect USB mode"
        isRustDspFallback -> "Unavailable (Rust DSP inactive)"
        pct >= 176 -> "Maximum boost • May strain earbuds or hearing"
        pct >= 151 -> "High boost • Keep system volume comfortable"
        else -> null
    }

    EqSection(title = "Volume Boost") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Loudness Maximizer",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (safetyCaption != null) {
                        Text(
                            text = safetyCaption,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (sliderEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accentColor.copy(alpha = if (pct > 100 && sliderEnabled) 0.16f else 0.10f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = sliderEnabled && pct > 100, onClick = onVolumeBoostReset),
                ) {
                    Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (pct > 100 && sliderEnabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            Slider(
                value = volumeBoostPercent.coerceIn(100f, 200f),
                onValueChange = onVolumeBoostChange,
                onValueChangeFinished = onVolumeBoostFinished,
                valueRange = 100f..200f,
                enabled = sliderEnabled,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
            )
        }
    }
}
