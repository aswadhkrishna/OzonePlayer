/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.ozone.player.dsp.OzoneRustAudioProcessor
import com.ozone.player.dsp.RustDspStatus
import com.ozone.player.dsp.RustEqMapper
import moe.rukamori.archivetune.LocalPlayerConnection
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.playback.EqCapabilities
import moe.rukamori.archivetune.playback.EqProfilesPayload
import moe.rukamori.archivetune.playback.dsp.BitPerfectUsbController
import moe.rukamori.archivetune.playback.dualplay.ChannelMode as DualPlayChannelMode
import moe.rukamori.archivetune.playback.dualplay.DualPlayChannelState
import moe.rukamori.archivetune.playback.ensureSoftwareDspActiveForLivePreview
import moe.rukamori.archivetune.playback.processor.GraphicEqAudioProcessor

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun EqualizerDialog(
    onDismiss: () -> Unit,
    openSystemEqualizer: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val eqCapabilities by playerConnection.service.eqCapabilities.collectAsStateWithLifecycle()

    val eqState = rememberEqualizerState()

    val caps =
        eqCapabilities ?: remember {
            EqCapabilities(
                bandCount = GraphicEqAudioProcessor.BAND_COUNT,
                minBandLevelMb = -1200,
                maxBandLevelMb = 1200,
                centerFreqHz = GraphicEqAudioProcessor.BAND_FREQUENCIES_HZ.toList(),
                systemPresets = GraphicEqAudioProcessor.CURATED_PRESETS.map { it.title },
            )
        }
    val bandCount = GraphicEqAudioProcessor.BAND_COUNT
    val minMb = caps.minBandLevelMb
    val maxMb = caps.maxBandLevelMb

    var preampLocal by rememberSaveable { mutableFloatStateOf(eqState.preampDb) }
    LaunchedEffect(eqState.preampDb, eqState.outputGainEnabled, eqState.outputGainMb) {
        preampLocal =
            if (kotlin.math.abs(eqState.preampDb) > 0.01f) eqState.preampDb
            else if (eqState.outputGainEnabled) (eqState.outputGainMb / 100f).coerceIn(-12f, 12f)
            else 0f
    }

    var toneBassLocal by rememberSaveable { mutableFloatStateOf(eqState.toneBassDb) }
    LaunchedEffect(eqState.toneBassDb) { toneBassLocal = eqState.toneBassDb }

    var toneTrebleLocal by rememberSaveable { mutableFloatStateOf(eqState.toneTrebleDb) }
    LaunchedEffect(eqState.toneTrebleDb) { toneTrebleLocal = eqState.toneTrebleDb }

    var balanceLocal by rememberSaveable { mutableFloatStateOf(eqState.balance) }
    LaunchedEffect(eqState.balance) { balanceLocal = eqState.balance }

    var bassBoostStrengthLocal by rememberSaveable { mutableIntStateOf(eqState.bassBoostStrength) }
    LaunchedEffect(eqState.bassBoostStrength) { bassBoostStrengthLocal = eqState.bassBoostStrength }

    var volumeBoostLocal by rememberSaveable { mutableFloatStateOf(eqState.volumeBoostPercent.coerceIn(100f, 200f)) }
    LaunchedEffect(eqState.volumeBoostPercent) {
        volumeBoostLocal = eqState.volumeBoostPercent.coerceIn(100f, 200f)
    }
    var showVolumeBoostWarning by rememberSaveable { mutableStateOf(false) }

    val bitPerfectStatus by BitPerfectUsbController.status.collectAsStateWithLifecycle()
    val isBitPerfectActive = BitPerfectUsbController.wanted || bitPerfectStatus is BitPerfectUsbController.Status.Active
    val rustDiagnostics by OzoneRustAudioProcessor.instance.diagnostics.collectAsStateWithLifecycle()
    val isRustDspFallback =
        !OzoneRustAudioProcessor.isNativeAvailable ||
            rustDiagnostics.status == RustDspStatus.FALLBACK

    var bandLevelsMb by remember { mutableStateOf(List(bandCount) { 0 }) }
    LaunchedEffect(eqState.bandLevelsRaw) {
        bandLevelsMb = GraphicEqAudioProcessor.resampleBandsTo15Mb(decodeBandLevelsMb(eqState.bandLevelsRaw))
    }

    fun previewLiveDsp(
        enabled: Boolean = eqState.eqEnabled,
        bands: List<Int> = bandLevelsMb,
        preamp: Float = preampLocal,
        toneBass: Float = toneBassLocal,
        toneTreble: Float = toneTrebleLocal,
        bal: Float = balanceLocal,
        bassBoostStr: Int = bassBoostStrengthLocal,
    ) {
        val isBitPerfectActive = BitPerfectUsbController.wanted || BitPerfectUsbController.isActive
        val isDualPlayActive = DualPlayChannelState.mode != DualPlayChannelMode.OFF
        val rustDsp = OzoneRustAudioProcessor.instance
        val rustInFallback =
            !OzoneRustAudioProcessor.isNativeAvailable ||
                rustDsp.diagnostics.value.status == RustDspStatus.FALLBACK
        val effectiveBalance = if (isDualPlayActive) 0f else bal
        rustDsp.setHardBypass(isBitPerfectActive || eqState.systemEffectsPassthrough)
        rustDsp.setBalance(effectiveBalance)
        rustDsp.updateEq(
            bands = RustEqMapper.mapBands(bands, eqEnabled = enabled),
            preampDb = preamp,
            bypass = !enabled,
        )

        GraphicEqAudioProcessor.updateConfig(
            enabled = enabled,
            bandsMb = if (rustInFallback) bands else List(bandCount) { 0 },
            preampDb = if (rustInFallback) preamp else 0f,
            toneBassDb = toneBass,
            toneTrebleDb = toneTreble,
            balance = if (rustInFallback) effectiveBalance else 0f,
            clarityEnabled = eqState.clarityEnabled,
            bassBoostDb = if (eqState.bassBoostEnabled && bassBoostStr > 0) {
                (bassBoostStr / 1000f) * GraphicEqAudioProcessor.MAX_BASS_BOOST_DB
            } else {
                0f
            },
            systemEffectsPassthrough = eqState.systemEffectsPassthrough,
        )
        playerConnection.service.ensureSoftwareDspActiveForLivePreview()
    }

    val profiles = remember(eqState.customProfilesJson) { decodeProfilesPayload(eqState.customProfilesJson).profiles }
    val (currentProfileTitle, currentProfileSupportingText) =
        resolveProfileTitleAndSubtitle(
            selectedProfileId = eqState.selectedProfileId,
            systemPresets = caps.systemPresets,
            profiles = profiles,
            flatString = stringResource(R.string.eq_flat),
            manualString = stringResource(R.string.eq_manual),
            customProfileString = stringResource(R.string.eq_custom_profile),
            systemPresetString = stringResource(R.string.eq_system_preset),
            profileHintString = stringResource(R.string.eq_profile_hint),
        )

    val coroutineScope = rememberCoroutineScope()
    var showSaveProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showManageProfilesDialog by rememberSaveable { mutableStateOf(false) }
    var pendingExportProfileJson by rememberSaveable { mutableStateOf<String?>(null) }

    val exportFileLauncher =
        rememberEqualizerExportLauncher(
            pendingJsonProvider = { pendingExportProfileJson },
            onClearPendingJson = { pendingExportProfileJson = null },
            coroutineScope = coroutineScope,
            context = context,
        )

    val importFileLauncher =
        rememberEqualizerImportLauncher(
            profiles = profiles,
            coroutineScope = coroutineScope,
            context = context,
            onImportApplied = { firstImported, updatedPayload, count ->
                applyProfileToEqualizer(eqState, firstImported, updatedPayload)
                android.widget.Toast
                    .makeText(
                        context,
                        context.getString(R.string.eq_import_success, count),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
            },
        )

    EqualizerSaveProfileDialog(
        isVisible = showSaveProfileDialog,
        profiles = profiles,
        bandCenterFreqHz = caps.centerFreqHz,
        bandLevelsMb = bandLevelsMb,
        outputGainMb = eqState.outputGainMb,
        bassBoostStrength = eqState.bassBoostStrength,
        virtualizerStrength = eqState.virtualizerStrength,
        preampDb = preampLocal,
        toneBassDb = toneBassLocal,
        toneTrebleDb = toneTrebleLocal,
        balance = balanceLocal,
        clarityEnabled = eqState.clarityEnabled,
        onSaveProfile = { newProfile, updatedPayload, filename ->
            eqState.setCustomProfilesJson(encodeProfilesPayload(updatedPayload))
            eqState.setSelectedProfileId("profile:${newProfile.id}")
            pendingExportProfileJson = encodeProfilesPayload(EqProfilesPayload(listOf(newProfile)))
            exportFileLauncher.launch(filename)
        },
        onDismiss = { showSaveProfileDialog = false },
    )

    EqualizerManageProfilesDialog(
        isVisible = showManageProfilesDialog,
        profiles = profiles,
        selectedProfileId = eqState.selectedProfileId,
        onSelectProfile = { profile ->
            applyProfileToEqualizer(eqState, profile)
        },
        onDeleteProfile = { profile, updatedPayload ->
            eqState.setCustomProfilesJson(encodeProfilesPayload(updatedPayload))
            if (eqState.selectedProfileId == "profile:${profile.id}") {
                eqState.setSelectedProfileId("manual")
            }
        },
        onDismiss = { showManageProfilesDialog = false },
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.equalizer),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = null,
                            )
                        }
                    },
                    actions = {
                        var showAutoEq by remember { mutableStateOf(false) }
                        if (showAutoEq) {
                            AutoEqPickerDialog(onDismiss = { showAutoEq = false })
                        }
                        var showSignalPath by remember { mutableStateOf(false) }
                        if (showSignalPath) {
                            SignalPathDialog(onDismiss = { showSignalPath = false })
                        }
                        IconButton(onClick = { showSignalPath = true }) {
                            Icon(
                                painter = painterResource(R.drawable.waves),
                                contentDescription = "Signal Path",
                            )
                        }
                        IconButton(onClick = { showAutoEq = true }) {
                            Icon(
                                painter = painterResource(R.drawable.headphones),
                                contentDescription = "AutoEq Headphone Correction",
                            )
                        }
                    },
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            scrolledContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                )

                EqualizerDialogContent(
                    eqEnabled = eqState.eqEnabled,
                    selectedProfileId = eqState.selectedProfileId,
                    currentProfileTitle = currentProfileTitle,
                    currentProfileSupportingText = currentProfileSupportingText,
                    caps = caps,
                    bandCount = bandCount,
                    bandLevelsMb = bandLevelsMb,
                    minMb = minMb,
                    maxMb = maxMb,
                    preampDb = preampLocal,
                    toneBassDb = toneBassLocal,
                    toneTrebleDb = toneTrebleLocal,
                    balance = balanceLocal,
                    clarityEnabled = eqState.clarityEnabled,
                    systemEffectsPassthrough = eqState.systemEffectsPassthrough,
                    bassBoostEnabled = eqState.bassBoostEnabled,
                    bassBoostStrengthLocal = bassBoostStrengthLocal,
                    playerConnection = playerConnection,
                    onEnabledChange = {
                        eqState.setEqEnabled(it)
                        if (it && eqState.selectedProfileId.isBlank()) eqState.setSelectedProfileId("manual")
                        previewLiveDsp(enabled = it)
                    },
                    onOpenSystemEqualizer = openSystemEqualizer,
                    onSelectProfileId = { eqState.setSelectedProfileId(it) },
                    onShowManageProfiles = { showManageProfilesDialog = true },
                    onShowSaveProfile = { showSaveProfileDialog = true },
                    onImportClick = { importFileLauncher.launch(arrayOf("application/json")) },
                    onResetBands = {
                        val zeroBands = List(bandCount) { 0 }
                        bandLevelsMb = zeroBands
                        eqState.setSelectedProfileId("flat")
                        eqState.setBandLevelsRaw(encodeBandLevelsMb(zeroBands))
                        eqState.setPreampDb(0f)
                        eqState.setToneBassDb(0f)
                        eqState.setToneTrebleDb(0f)
                        eqState.setBalance(0f)
                        eqState.setClarityEnabled(false)
                        volumeBoostLocal = 100f
                        eqState.setVolumeBoostPercent(100f)
                        OzoneRustAudioProcessor.instance.setVolumeBoostPercent(100f)
                        previewLiveDsp(bands = zeroBands, preamp = 0f, toneBass = 0f, toneTreble = 0f, bal = 0f)
                    },
                    onBandLevelsChange = {
                        bandLevelsMb = it
                        previewLiveDsp(bands = it)
                    },
                    onBandLevelsChangeFinished = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setBandLevelsRaw(encodeBandLevelsMb(bandLevelsMb))
                    },
                    onPreampChange = {
                        preampLocal = it
                        previewLiveDsp(preamp = it)
                    },
                    onPreampFinished = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setPreampDb(it)
                    },
                    onToneBassChange = {
                        toneBassLocal = it
                        previewLiveDsp(toneBass = it)
                    },
                    onToneBassFinished = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setToneBassDb(it)
                    },
                    onToneTrebleChange = {
                        toneTrebleLocal = it
                        previewLiveDsp(toneTreble = it)
                    },
                    onToneTrebleFinished = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setToneTrebleDb(it)
                    },
                    onBalanceChange = {
                        balanceLocal = it
                        previewLiveDsp(bal = it)
                    },
                    onBalanceFinished = {
                        eqState.setBalance(it)
                    },
                    onClarityChange = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setClarityEnabled(it)
                    },
                    onSystemEffectsPassthroughChange = {
                        eqState.setSystemEffectsPassthrough(it)
                    },
                    onBassBoostEnabledChange = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setBassBoostEnabled(it)
                    },
                    onBassBoostStrengthChange = {
                        bassBoostStrengthLocal = it
                        previewLiveDsp(bassBoostStr = it)
                    },
                    onBassBoostFinished = {
                        if (eqState.selectedProfileId != "beast_mode") {
                            eqState.setSelectedProfileId("manual")
                        }
                        eqState.setBassBoostStrength(it)
                    },
                    volumeBoostPercent = volumeBoostLocal,
                    isBitPerfectActive = isBitPerfectActive,
                    isRustDspFallback = isRustDspFallback,
                    onVolumeBoostChange = { nextPercent ->
                        val clamped = nextPercent.coerceIn(100f, 200f)
                        if (!eqState.volumeBoostHighWarningAck && clamped > 150f) {
                            volumeBoostLocal = 150f
                            OzoneRustAudioProcessor.instance.setVolumeBoostPercent(150f)
                            playerConnection.service.ensureSoftwareDspActiveForLivePreview()
                            showVolumeBoostWarning = true
                        } else {
                            volumeBoostLocal = clamped
                            OzoneRustAudioProcessor.instance.setVolumeBoostPercent(clamped)
                            playerConnection.service.ensureSoftwareDspActiveForLivePreview()
                        }
                    },
                    onVolumeBoostFinished = {
                        eqState.setVolumeBoostPercent(volumeBoostLocal)
                    },
                    onVolumeBoostReset = {
                        volumeBoostLocal = 100f
                        OzoneRustAudioProcessor.instance.setVolumeBoostPercent(100f)
                        playerConnection.service.ensureSoftwareDspActiveForLivePreview()
                        eqState.setVolumeBoostPercent(100f)
                    },
                )
            }
        }
    }

    if (showVolumeBoostWarning) {
        AlertDialog(
            onDismissRequest = { showVolumeBoostWarning = false },
            title = { Text(text = "High Volume Boost (>150%)") },
            text = {
                Text(
                    text = "Boost above 150% increases perceived loudness aggressively and can cause ear fatigue or earbud damage at high system volume.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        eqState.setVolumeBoostHighWarningAck(true)
                        showVolumeBoostWarning = false
                    },
                ) {
                    Text(text = "Unlock 200%")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        volumeBoostLocal = 150f
                        OzoneRustAudioProcessor.instance.setVolumeBoostPercent(150f)
                        eqState.setVolumeBoostPercent(150f)
                        showVolumeBoostWarning = false
                    },
                ) {
                    Text(text = "Keep at 150%")
                }
            },
        )
    }
}
