/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import moe.rukamori.archivetune.ui.component.GlassDefaults
import moe.rukamori.archivetune.ui.component.GlassScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.LocalDatabase
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.DisableScreenshotKey
import moe.rukamori.archivetune.constants.EnableHapticFeedbackKey
import moe.rukamori.archivetune.constants.PauseListenHistoryKey
import moe.rukamori.archivetune.constants.PauseSearchHistoryKey
import moe.rukamori.archivetune.ui.component.DefaultDialog
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.ui.settings.SettingsDimensions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySettings(navController: NavController) {
    val database = LocalDatabase.current
    val (pauseListenHistory, onPauseListenHistoryChange) =
        rememberPreference(
            key = PauseListenHistoryKey,
            defaultValue = false,
        )
    val (pauseSearchHistory, onPauseSearchHistoryChange) =
        rememberPreference(
            key = PauseSearchHistoryKey,
            defaultValue = false,
        )
    val (disableScreenshot, onDisableScreenshotChange) =
        rememberPreference(
            key = DisableScreenshotKey,
            defaultValue = false,
        )
    val (enableHapticFeedback, onEnableHapticFeedbackChange) =
        rememberPreference(
            key = EnableHapticFeedbackKey,
            defaultValue = true,
        )

    val viewModel: PrivacySettingsViewModel = hiltViewModel()
    val consentState by viewModel.consentState.collectAsStateWithLifecycle()
    val deleteState by viewModel.deleteState.collectAsStateWithLifecycle()

    var showClearListenHistoryDialog by remember {
        mutableStateOf(false)
    }

    if (showClearListenHistoryDialog) {
        DefaultDialog(
            onDismiss = { showClearListenHistoryDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.clear_listen_history_confirm),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showClearListenHistoryDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showClearListenHistoryDialog = false
                        database.query {
                            clearListenHistory()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    var showClearSearchHistoryDialog by remember {
        mutableStateOf(false)
    }

    if (showClearSearchHistoryDialog) {
        DefaultDialog(
            onDismiss = { showClearSearchHistoryDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.clear_search_history_confirm),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(
                    onClick = { showClearSearchHistoryDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showClearSearchHistoryDialog = false
                        database.query {
                            clearSearchHistory()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }

    var showDeleteAnalyticsDialog by remember {
        mutableStateOf(false)
    }

    if (showDeleteAnalyticsDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAnalyticsDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteAnalyticsDialog = false
                        viewModel.deleteInstallation()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAnalyticsDialog = false },
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
            title = { Text(stringResource(R.string.analytics_delete_data)) },
            text = { Text(stringResource(R.string.analytics_delete_confirm)) },
        )
    }

    var showDeleteErrorDialog by remember {
        mutableStateOf(false)
    }
    var deleteErrorMessage by remember {
        mutableStateOf("")
    }

    if (showDeleteErrorDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteErrorDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteErrorDialog = false
                        viewModel.retryDelete()
                    },
                ) {
                    Text(text = stringResource(R.string.analytics_delete_retry))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteErrorDialog = false },
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
            title = { Text(stringResource(R.string.analytics_delete_failed, deleteErrorMessage)) },
            text = { Text(stringResource(R.string.analytics_delete_retry)) },
        )
    }

    // Observe delete state for error dialog
    androidx.compose.runtime.LaunchedEffect(deleteState) {
        if (deleteState is PrivacySettingsViewModel.DeleteState.Error) {
            deleteErrorMessage = (deleteState as PrivacySettingsViewModel.DeleteState.Error).message
            showDeleteErrorDialog = true
        }
    }

    GlassScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.privacy)) },
                navigationIcon = {
                    IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
                colors = GlassDefaults.topAppBarColors(),
            )
        },
    ) { innerPadding ->
        val topPadding = innerPadding.calculateTopPadding()

        Column(
            Modifier
                .padding(top = topPadding)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .playerAwareBottomPadding()
                .padding(bottom = SettingsDimensions.ScreenBottomPadding),
        ) {
            // Privacy and Analytics section
            PreferenceGroup(title = stringResource(R.string.privacy_analytics)) {
                item {
                    val checked = when (consentState) {
                        is PrivacySettingsViewModel.ConsentState.Enabled -> true
                        is PrivacySettingsViewModel.ConsentState.Loading -> false
                        else -> false
                    }
                    // SwitchPreference.onCheckedChange is non-nullable; loading/disabled
                    // behaviour is expressed via isEnabled plus a guard inside the callback.
                    SwitchPreference(
                        title = { Text(stringResource(R.string.analytics_opt_in)) },
                        description = stringResource(R.string.analytics_opt_in_summary),
                        icon = { Icon(painterResource(R.drawable.stats), null) },
                        checked = checked,
                        onCheckedChange = { newValue ->
                            if (consentState !is PrivacySettingsViewModel.ConsentState.Loading) {
                                viewModel.updateConsent(newValue)
                            }
                        },
                        isEnabled = consentState !is PrivacySettingsViewModel.ConsentState.Loading,
                    )
                }

                // Data collected info
                when (consentState) {
                    is PrivacySettingsViewModel.ConsentState.Enabled -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.analytics_data_collected),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(text = stringResource(R.string.analytics_data_events), style = MaterialTheme.typography.bodySmall)
                                Text(text = stringResource(R.string.analytics_data_app_version), style = MaterialTheme.typography.bodySmall)
                                Text(text = stringResource(R.string.analytics_data_android_version), style = MaterialTheme.typography.bodySmall)
                                Text(text = stringResource(R.string.analytics_data_device_category), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = stringResource(R.string.analytics_data_never),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(text = stringResource(R.string.analytics_data_never_pii), style = MaterialTheme.typography.bodySmall)
                                Text(text = stringResource(R.string.analytics_data_never_content), style = MaterialTheme.typography.bodySmall)
                                Text(text = stringResource(R.string.analytics_data_never_location), style = MaterialTheme.typography.bodySmall)
                                Text(text = stringResource(R.string.analytics_data_never_advertising), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    is PrivacySettingsViewModel.ConsentState.Disabled,
                    is PrivacySettingsViewModel.ConsentState.Loading,
                    is PrivacySettingsViewModel.ConsentState.Error -> {
                        // No additional info shown when disabled, loading, or error
                    }
                }

                item {
                    val isDeleting = deleteState is PrivacySettingsViewModel.DeleteState.Deleting
                    val showButton = consentState is PrivacySettingsViewModel.ConsentState.Enabled
                    if (showButton) {
                        PreferenceEntry(
                            title = { Text(stringResource(R.string.analytics_delete_data)) },
                            icon = { Icon(painterResource(R.drawable.delete_history), null) },
                            onClick = { if (!isDeleting) showDeleteAnalyticsDialog = true },
                            isEnabled = !isDeleting,
                        )
                    }
                }
            }

            PreferenceGroup(title = stringResource(R.string.listen_history)) {
                item {
                    SwitchPreference(
                        title = { Text(stringResource(R.string.pause_listen_history)) },
                        icon = { Icon(painterResource(R.drawable.history), null) },
                        checked = pauseListenHistory,
                        onCheckedChange = onPauseListenHistoryChange,
                    )
                }

                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.clear_listen_history)) },
                        icon = { Icon(painterResource(R.drawable.delete_history), null) },
                        onClick = { showClearListenHistoryDialog = true },
                    )
                }
            }

            PreferenceGroup(title = stringResource(R.string.search_history)) {
                item {
                    SwitchPreference(
                        title = { Text(stringResource(R.string.pause_search_history)) },
                        icon = { Icon(painterResource(R.drawable.search_off), null) },
                        checked = pauseSearchHistory,
                        onCheckedChange = onPauseSearchHistoryChange,
                    )
                }

                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.clear_search_history)) },
                        icon = { Icon(painterResource(R.drawable.clear_all), null) },
                        onClick = { showClearSearchHistoryDialog = true },
                    )
                }
            }

            PreferenceGroup(title = stringResource(R.string.misc)) {
                item {
                    SwitchPreference(
                        title = { Text(stringResource(R.string.haptics)) },
                        description = stringResource(R.string.haptics_desc),
                        icon = { Icon(painterResource(R.drawable.vibration), null) },
                        checked = enableHapticFeedback,
                        onCheckedChange = onEnableHapticFeedbackChange,
                    )
                }

                item {
                    SwitchPreference(
                        title = { Text(stringResource(R.string.disable_screenshot)) },
                        description = stringResource(R.string.disable_screenshot_desc),
                        icon = { Icon(painterResource(R.drawable.screenshot), null) },
                        checked = disableScreenshot,
                        onCheckedChange = onDisableScreenshotChange,
                    )
                }
            }
        }
    }
}
