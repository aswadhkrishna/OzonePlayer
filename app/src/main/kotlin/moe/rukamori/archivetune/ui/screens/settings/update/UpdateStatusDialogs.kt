/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.UpdateChannel
import moe.rukamori.archivetune.utils.AppUpdateLogic
import moe.rukamori.archivetune.utils.UpdateInstallPhase
import moe.rukamori.archivetune.utils.UpdateInstallState
import kotlin.math.roundToInt

@Composable
internal fun UpdateCheckingDialog() {
    AlertDialog(
        onDismissRequest = {},
        icon = {
            LoadingIndicator(
                modifier = Modifier.size(24.dp),
            )
        },
        title = {
            Text(
                text = stringResource(R.string.updates_status_checking),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        confirmButton = {},
    )
}

@Composable
internal fun UpdateDownloadDialog(
    updateChannel: UpdateChannel,
    latestCommitSha: String?,
    version: String?,
    installState: UpdateInstallState,
    onAllowPermission: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val rawProgress =
        when (installState.phase) {
            UpdateInstallPhase.DOWNLOADING -> installState.downloadFraction
            UpdateInstallPhase.INSTALLING -> installState.installProgress
            else -> null
        }
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress ?: 0f,
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "updateDownloadProgress",
    )
    val centeredDialogContentModifier = remember { Modifier.fillMaxWidth() }
    val determinateProgressModifier = remember { Modifier.size(96.dp) }
    val determinateIndicatorModifier = remember { Modifier.fillMaxSize() }
    val indeterminateIndicatorModifier = remember { Modifier.size(72.dp) }

    val versionLabel =
        buildString {
            when (updateChannel) {
                UpdateChannel.DAILY_NIGHTLY -> append("${context.getString(R.string.ui_app_name)} Nightly")
                else -> append(context.getString(R.string.ui_app_name))
            }
            append(' ')
            if (updateChannel == UpdateChannel.NIGHTLY) {
                append(latestCommitSha?.take(7) ?: version ?: installState.versionTag ?: "?")
            } else {
                append(version ?: installState.versionTag ?: "?")
            }
        }

    val dialogTitle =
        when (installState.phase) {
            UpdateInstallPhase.PERMISSION_REQUIRED -> "Install permission needed"
            UpdateInstallPhase.READY_TO_INSTALL,
            UpdateInstallPhase.INSTALLING,
            -> stringResource(R.string.installing_update)
            UpdateInstallPhase.INSTALLER_OPENED -> "Installer opened"
            UpdateInstallPhase.TIMEOUT -> "Installer did not respond"
            UpdateInstallPhase.SIGNATURE_CONFLICT -> stringResource(R.string.update_reinstall_title)
            UpdateInstallPhase.FAILED -> "Update could not finish"
            UpdateInstallPhase.SUCCESS -> "Update installed"
            UpdateInstallPhase.IDLE,
            UpdateInstallPhase.DOWNLOADING,
            -> versionLabel
        }

    val isDismissable =
        installState.phase !in setOf(UpdateInstallPhase.DOWNLOADING, UpdateInstallPhase.INSTALLING)

    AlertDialog(
        onDismissRequest = { if (isDismissable) onDismiss() },
        title = {
            Text(
                text = dialogTitle,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = centeredDialogContentModifier,
            )
        },
        text = {
            Column(
                modifier = centeredDialogContentModifier,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (installState.phase) {
                    UpdateInstallPhase.PERMISSION_REQUIRED -> {
                        Text(
                            text =
                                if (installState.hasCachedApk) {
                                    "Allow OzonePlayer to install updates once, then we'll install the downloaded update automatically."
                                } else {
                                    "Allow OzonePlayer to install updates once, then we'll download & install automatically."
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    UpdateInstallPhase.DOWNLOADING -> {
                        if (rawProgress != null) {
                            Box(
                                modifier = determinateProgressModifier,
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularWavyProgressIndicator(
                                    progress = { animatedProgress },
                                    modifier = determinateIndicatorModifier,
                                )
                                Text(
                                    text =
                                        stringResource(
                                            R.string.download_progress_percent,
                                            (animatedProgress * 100f).roundToInt().coerceIn(0, 100),
                                        ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            CircularWavyProgressIndicator(
                                modifier = indeterminateIndicatorModifier,
                            )
                        }
                        if (installState.downloadedBytes > 0L) {
                            val progressDetail =
                                if (installState.totalBytes > 0L) {
                                    "${AppUpdateLogic.formatBytes(installState.downloadedBytes)} / ${AppUpdateLogic.formatBytes(installState.totalBytes)}"
                                } else {
                                    AppUpdateLogic.formatBytes(installState.downloadedBytes)
                                }
                            Text(
                                text = progressDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    UpdateInstallPhase.READY_TO_INSTALL,
                    UpdateInstallPhase.INSTALLING,
                    -> {
                        Text(
                            text = stringResource(R.string.installing_update_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (rawProgress != null && rawProgress > 0f && rawProgress < 1f) {
                            CircularWavyProgressIndicator(
                                progress = { animatedProgress },
                                modifier = determinateProgressModifier,
                            )
                        } else {
                            CircularWavyProgressIndicator(
                                modifier = indeterminateIndicatorModifier,
                            )
                        }
                    }

                    UpdateInstallPhase.INSTALLER_OPENED -> {
                        Text(
                            text = "Installer opened — confirm update to finish.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onRetryInstall,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Open Installer Again")
                        }
                        OutlinedButton(
                            onClick = onOpenInBrowser,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Download from GitHub")
                        }
                    }

                    UpdateInstallPhase.TIMEOUT -> {
                        Text(
                            text = installState.errorMessage ?: "The system installer did not respond yet. No re-download needed.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onRetryInstall,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Open Installer Again")
                        }
                        OutlinedButton(
                            onClick = onOpenInBrowser,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Download from GitHub")
                        }
                    }

                    UpdateInstallPhase.FAILED,
                    UpdateInstallPhase.SIGNATURE_CONFLICT,
                    -> {
                        Text(
                            text = installState.errorMessage ?: stringResource(R.string.error_unknown),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (installState.hasCachedApk && installState.phase == UpdateInstallPhase.FAILED) {
                            Button(
                                onClick = onRetryInstall,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Retry Install")
                            }
                        }
                        TextButton(
                            onClick = onOpenInBrowser,
                        ) {
                            Text("Install via Browser")
                        }
                    }

                    UpdateInstallPhase.SUCCESS -> {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    UpdateInstallPhase.IDLE -> Unit
                }
            }
        },
        confirmButton = {
            when (installState.phase) {
                UpdateInstallPhase.PERMISSION_REQUIRED -> {
                    Button(onClick = onAllowPermission) {
                        Text("Allow Permission")
                    }
                }
                UpdateInstallPhase.DOWNLOADING -> {
                    TextButton(onClick = onCancel) {
                        Text(text = stringResource(android.R.string.cancel))
                    }
                }
                UpdateInstallPhase.INSTALLER_OPENED,
                UpdateInstallPhase.TIMEOUT,
                UpdateInstallPhase.FAILED,
                UpdateInstallPhase.SIGNATURE_CONFLICT,
                UpdateInstallPhase.SUCCESS,
                -> {
                    TextButton(onClick = onDismiss) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
                UpdateInstallPhase.READY_TO_INSTALL,
                UpdateInstallPhase.INSTALLING,
                UpdateInstallPhase.IDLE,
                -> Unit
            }
        },
        dismissButton = {
            if (installState.phase == UpdateInstallPhase.PERMISSION_REQUIRED) {
                TextButton(onClick = onCancel) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            }
        },
    )
}

@Composable
internal fun UpdateUpToDateDialog(
    version: String?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.updates_status_current),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = version ?: BuildConfig.VERSION_NAME,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}

@Composable
internal fun UpdateErrorDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.error),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.error_loading_changelog),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Text(
                text = errorMessage ?: "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.ok))
            }
        },
    )
}
