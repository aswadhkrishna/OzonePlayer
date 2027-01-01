/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import moe.rukamori.archivetune.constants.UpdateChannel
import moe.rukamori.archivetune.utils.UpdateInstallPhase
import moe.rukamori.archivetune.utils.UpdateInstallState

@Composable
internal fun UpdateScreenDialogsHost(
    enableNotificationDialog: MutableState<Boolean>,
    onConfirmEnableNotification: () -> Unit,
    nightlyChannelDialog: MutableState<Boolean>,
    onConfirmNightly: () -> Unit,
    dailyNightlyChannelDialog: MutableState<Boolean>,
    onConfirmDailyNightly: () -> Unit,
    showCheckingDialog: Boolean,
    installState: UpdateInstallState,
    onAllowPermission: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismissInstallState: () -> Unit,
    updateChannel: UpdateChannel,
    latestCommitSha: String?,
    downloadVersion: String?,
    upToDateDialog: MutableState<Boolean>,
    errorDialog: MutableState<Boolean>,
    errorMessage: String?,
) {
    if (enableNotificationDialog.value) {
        EnableUpdateNotificationConfirmDialog(
            onConfirm = { enableNotificationDialog.value = false; onConfirmEnableNotification() },
            onDismiss = { enableNotificationDialog.value = false },
        )
    }
    if (nightlyChannelDialog.value) {
        NightlyChannelConfirmDialog(
            onConfirm = { nightlyChannelDialog.value = false; onConfirmNightly() },
            onDismiss = { nightlyChannelDialog.value = false },
        )
    }
    if (dailyNightlyChannelDialog.value) {
        DailyNightlyChannelConfirmDialog(
            onConfirm = { dailyNightlyChannelDialog.value = false; onConfirmDailyNightly() },
            onDismiss = { dailyNightlyChannelDialog.value = false },
        )
    }
    if (showCheckingDialog) UpdateCheckingDialog()
    if (installState.phase != UpdateInstallPhase.IDLE) {
        UpdateDownloadDialog(
            updateChannel = updateChannel,
            latestCommitSha = latestCommitSha,
            version = downloadVersion,
            installState = installState,
            onAllowPermission = onAllowPermission,
            onRetryInstall = onRetryInstall,
            onOpenInBrowser = onOpenInBrowser,
            onCancel = onCancelDownload,
            onDismiss = onDismissInstallState,
        )
    }
    if (upToDateDialog.value) {
        UpdateUpToDateDialog(version = downloadVersion, onDismiss = { upToDateDialog.value = false })
    }
    if (errorDialog.value) {
        UpdateErrorDialog(errorMessage = errorMessage, onDismiss = { errorDialog.value = false })
    }
}
