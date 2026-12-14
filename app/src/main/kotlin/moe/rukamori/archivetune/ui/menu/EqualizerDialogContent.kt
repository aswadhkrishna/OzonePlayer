/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.playback.EqCapabilities
import moe.rukamori.archivetune.playback.PlayerConnection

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
