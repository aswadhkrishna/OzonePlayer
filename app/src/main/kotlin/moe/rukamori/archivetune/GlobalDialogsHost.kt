package moe.rukamori.archivetune

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button
import moe.rukamori.archivetune.ui.component.DefaultDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.constants.CoachTipDualPlaySeenKey
import moe.rukamori.archivetune.constants.CoachTipKineticLyricsSeenKey
import moe.rukamori.archivetune.constants.CoachTipLanguageSwitchSeenKey
import moe.rukamori.archivetune.constants.HasCompletedFeatureGuideKey
import moe.rukamori.archivetune.constants.LastSeenWhatsNewVersionKey
import moe.rukamori.archivetune.constants.OnboardingCompletedKey
import moe.rukamori.archivetune.ui.player.player_0.dualplay.DualPlayInterceptDialog
import moe.rukamori.archivetune.ui.screens.settings.UpdateStep
import moe.rukamori.archivetune.ui.screens.whatsnew.FeatureQuickGuideSheet
import moe.rukamori.archivetune.ui.screens.whatsnew.ReleaseGuideOverlayState
import moe.rukamori.archivetune.ui.screens.whatsnew.WhatsNewSheet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.datastore.preferences.core.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.constants.AppBarHeight
import moe.rukamori.archivetune.constants.HasPressedStarKey
import moe.rukamori.archivetune.constants.LaunchCountKey
import moe.rukamori.archivetune.constants.RemindAfterKey
import moe.rukamori.archivetune.constants.UpdateChannel
import moe.rukamori.archivetune.constants.UpdateRemindLaterTimestampKey
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.network.NetworkBannerUiState
import moe.rukamori.archivetune.playback.PlayerConnection
import moe.rukamori.archivetune.share.AppShareHelper
import moe.rukamori.archivetune.share.SharePromptConfig
import moe.rukamori.archivetune.share.SharePromptContext
import moe.rukamori.archivetune.share.SharePromptViewModel
import moe.rukamori.archivetune.ui.PlayerViewModel
import moe.rukamori.archivetune.ui.component.BottomSheetMenu
import moe.rukamori.archivetune.ui.component.BottomSheetPage
import moe.rukamori.archivetune.ui.component.BottomSheetPageState
import moe.rukamori.archivetune.ui.component.MarkdownText
import moe.rukamori.archivetune.ui.component.MenuState
import moe.rukamori.archivetune.ui.component.NetworkStatusBanner
import moe.rukamori.archivetune.ui.component.ShareWithFriendsBottomSheet
import moe.rukamori.archivetune.ui.component.SineWaveLine
import moe.rukamori.archivetune.ui.component.StarDialog
import moe.rukamori.archivetune.ui.menu.YouTubeSongMenu
import moe.rukamori.archivetune.ui.screens.Screens
import moe.rukamori.archivetune.ui.state.PlayerUiState
import moe.rukamori.archivetune.ui.utils.LocalPlayerIsExpanded
import moe.rukamori.archivetune.utils.AppUpdateInstaller
import moe.rukamori.archivetune.utils.AppUpdateLogic
import moe.rukamori.archivetune.utils.UpdateInstallPhase
import moe.rukamori.archivetune.utils.UpdateNotificationManager
import moe.rukamori.archivetune.utils.Updater
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.utils.getAsync
import moe.rukamori.archivetune.utils.reportException
import moe.rukamori.archivetune.viewmodels.BackupCategory
import moe.rukamori.archivetune.viewmodels.BackupRestoreViewModel
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

@Composable
fun BoxScope.GlobalDialogsHost(
    navController: NavController,
    playerConnection: PlayerConnection?,
    bottomSheetPageState: BottomSheetPageState,
    menuState: MenuState,
    networkBannerState: NetworkBannerUiState,
    pendingBackupRestoreUri: Uri?,
    onDismissBackupRestore: () -> Unit,
    splashDone: Boolean,
    playerViewModel: PlayerViewModel? = null,
    searchActive: Boolean = false,
    shouldShowTopBar: Boolean = false,
    topInset: Dp = WindowInsets.systemBars.asPaddingValues().calculateTopPadding(),
    updateChannel: UpdateChannel = defaultUpdateChannel,
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
    sharePromptViewModel: SharePromptViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    var latestVersionName by remember { mutableStateOf(BuildConfig.VERSION_NAME) }
    var latestUpdateChannel by remember { mutableStateOf(defaultUpdateChannel) }
    var latestImageUrl by remember { mutableStateOf<String?>(null) }
    val releaseNotesState = remember { mutableStateOf<String?>(null) }
    val installState by AppUpdateInstaller.installState.collectAsState()
    val isUpdateFlowBusy =
        installState.phase in setOf(
            UpdateInstallPhase.PERMISSION_REQUIRED,
            UpdateInstallPhase.DOWNLOADING,
            UpdateInstallPhase.READY_TO_INSTALL,
            UpdateInstallPhase.INSTALLING,
            UpdateInstallPhase.INSTALLER_OPENED,
            UpdateInstallPhase.TIMEOUT,
            UpdateInstallPhase.FAILED,
            UpdateInstallPhase.SIGNATURE_CONFLICT,
            UpdateInstallPhase.SUCCESS,
        )
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val installPermissionLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
        ) {
            AppUpdateInstaller.onResumeCheckPendingUpdate(context)
        }
    DisposableEffect(lifecycleOwner, context) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    AppUpdateInstaller.onResumeCheckPendingUpdate(context)
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var isUpdateSheetShowing by remember { mutableStateOf(false) }

    LaunchedEffect(bottomSheetPageState.isVisible) {
        if (!bottomSheetPageState.isVisible && isUpdateSheetShowing && !isUpdateFlowBusy) {
            isUpdateSheetShowing = false
            context.dataStore.edit { prefs ->
                prefs[UpdateRemindLaterTimestampKey] = System.currentTimeMillis()
            }
        }
    }

    val updateSheetContent: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "v$latestVersionName",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            SineWaveLine(
                modifier = Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 8.dp),
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f),
                alpha = 0.95f,
                strokeWidth = 4.dp,
                amplitude = 4.dp,
                waves = 7.6f,
                animate = true,
                animationDurationMillis = 2000,
                samples = 400,
            )
        }
        latestImageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            AsyncImage(
                model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(16.dp)),
            )
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
        ) {
            val notes = releaseNotesState.value
            if (notes != null && notes.isNotBlank()) {
                MarkdownText(
                    markdown = notes,
                    modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Text(
                    text = stringResource(R.string.release_notes_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        val isCanarySheet = latestUpdateChannel == UpdateChannel.DAILY_NIGHTLY
        val sheetDownloadUrl =
            if (isCanarySheet) Updater.getLatestCanaryDownloadUrl() else Updater.getLatestDownloadUrl()
        val sheetDigest =
            if (isCanarySheet) Updater.getLatestCanaryDownloadDigest() else Updater.getLatestDownloadDigest()
        val sheetReleasePageUrl = Updater.getLatestReleasePageUrl(isCanary = isCanarySheet)
        val openBrowserEscapeHatch: () -> Unit = {
            val targetUrl =
                installState.downloadUrl?.takeIf { it.isNotBlank() }
                    ?: sheetDownloadUrl.takeIf { it.isNotBlank() }
                    ?: sheetReleasePageUrl
            runCatching { uriHandler.openUri(targetUrl) }.onFailure {
                navController.navigate("settings/update") { launchSingleTop = true }
            }
        }

        if (isUpdateFlowBusy) {
            Spacer(Modifier.height(16.dp))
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { AppUpdateInstaller.cancelActiveUpdate(context) },
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                        androidx.compose.material3.Button(
                            onClick = {
                                runCatching {
                                    installPermissionLauncher.launch(
                                        AppUpdateInstaller.createInstallPermissionIntent(context),
                                    )
                                }.onFailure {
                                    AppUpdateInstaller.openInstallPermissionSettings(context)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(text = "Allow Permission")
                        }
                    }
                }

                UpdateInstallPhase.DOWNLOADING -> {
                    val fraction = installState.downloadFraction
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val statusText =
                            if (fraction != null) {
                                "${(fraction * 100).toInt()}% (${AppUpdateLogic.formatBytes(installState.downloadedBytes)} / ${AppUpdateLogic.formatBytes(installState.totalBytes)})"
                            } else {
                                stringResource(R.string.downloading_update)
                            }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        TextButton(onClick = { AppUpdateInstaller.cancelActiveUpdate(context) }) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }
                }

                UpdateInstallPhase.READY_TO_INSTALL,
                UpdateInstallPhase.INSTALLING,
                -> {
                    val progress = installState.installProgress
                    if (progress != null && progress > 0f && progress < 1f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.installing_update),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }

                UpdateInstallPhase.INSTALLER_OPENED,
                UpdateInstallPhase.TIMEOUT,
                -> {
                    Text(
                        text =
                            if (installState.phase == UpdateInstallPhase.TIMEOUT) {
                                installState.errorMessage ?: "The system installer did not respond yet."
                            } else {
                                "Installer opened — confirm update to finish."
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = openBrowserEscapeHatch,
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(text = "Download from GitHub", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        androidx.compose.material3.Button(
                            onClick = { AppUpdateInstaller.retryInstallOnly(context) },
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(text = "Open Installer Again", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                UpdateInstallPhase.FAILED,
                UpdateInstallPhase.SIGNATURE_CONFLICT,
                -> {
                    Text(
                        text = installState.errorMessage ?: stringResource(R.string.error_unknown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = openBrowserEscapeHatch,
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(text = "Install via Browser", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (installState.hasCachedApk && installState.phase == UpdateInstallPhase.FAILED) {
                            androidx.compose.material3.Button(
                                onClick = { AppUpdateInstaller.retryInstallOnly(context) },
                                modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(text = "Retry Install", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            androidx.compose.material3.Button(
                                onClick = { AppUpdateInstaller.dismissState() },
                                modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(text = stringResource(android.R.string.ok))
                            }
                        }
                    }
                }

                UpdateInstallPhase.SUCCESS -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Update installed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        TextButton(onClick = { AppUpdateInstaller.dismissState(); isUpdateSheetShowing = false; bottomSheetPageState.dismiss() }) {
                            Text(text = stringResource(android.R.string.ok))
                        }
                    }
                }

                UpdateInstallPhase.IDLE -> Unit
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        coroutineScope.launch {
                            context.dataStore.edit { prefs ->
                                prefs[UpdateRemindLaterTimestampKey] = System.currentTimeMillis()
                            }
                        }
                        isUpdateSheetShowing = false
                        bottomSheetPageState.dismiss()
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        text = stringResource(R.string.remind_me_later),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                androidx.compose.material3.Button(
                    onClick = {
                        if (BuildConfig.DISTRIBUTION == "gms") {
                            if (sheetDownloadUrl.isNotBlank()) {
                                AppUpdateInstaller.startOrResumeUpdate(
                                    context = context,
                                    versionTag = latestVersionName,
                                    downloadUrl = sheetDownloadUrl,
                                    releasePageUrl = sheetReleasePageUrl,
                                    sha256Digest = sheetDigest,
                                )
                            } else {
                                isUpdateSheetShowing = false
                                bottomSheetPageState.dismiss()
                                val releaseUrl = sheetReleasePageUrl.ifBlank {
                                    "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
                                }
                                AppUpdateInstaller.openReleaseInBrowser(context, releaseUrl)
                                    .onFailure {
                                        try {
                                            uriHandler.openUri(releaseUrl)
                                        } catch (_: Exception) {
                                            navController.navigate("settings/update") {
                                                launchSingleTop = true
                                            }
                                        }
                                    }
                            }
                        } else {
                            isUpdateSheetShowing = false
                            bottomSheetPageState.dismiss()
                            val releaseUrl = sheetDownloadUrl.ifBlank {
                                sheetReleasePageUrl.ifBlank {
                                    "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
                                }
                            }
                            AppUpdateInstaller.openReleaseInBrowser(context, releaseUrl)
                                .onFailure {
                                    try {
                                        uriHandler.openUri(releaseUrl)
                                    } catch (_: Exception) {
                                        navController.navigate("settings/update") {
                                            launchSingleTop = true
                                        }
                                    }
                                }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        text = stringResource(R.string.update_now),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        while (playerConnection == null) {
            delay(100)
        }
        delay(500)
        val lastCheck = Updater.lastCheckTime
        val shouldCheck =
            BuildConfig.UPDATER_AVAILABLE &&
                (lastCheck == -1L || System.currentTimeMillis() - lastCheck > 10.minutes.inWholeMilliseconds)
        if (shouldCheck) {
            val isCanary =
                BuildConfig.VERSION_NAME.startsWith("canary.") ||
                    BuildConfig.NIGHTLY_BUILD_HASH.isNotBlank()
            val targetChannel = if (isCanary) UpdateChannel.DAILY_NIGHTLY else UpdateChannel.STABLE
            val versionResult =
                if (targetChannel == UpdateChannel.DAILY_NIGHTLY) {
                    Updater.getLatestCanaryVersionName()
                } else {
                    Updater.getLatestVersionName()
                }
            versionResult.onSuccess {
                if (Updater.isUpdateAvailable(it, BuildConfig.VERSION_NAME)) {
                    latestUpdateChannel = targetChannel
                    latestVersionName = it
                    latestImageUrl =
                        if (targetChannel == UpdateChannel.DAILY_NIGHTLY) {
                            Updater.getLatestCanaryReleaseInfo().getOrNull()?.imageUrl
                        } else {
                            Updater.getLatestReleaseInfo().getOrNull()?.imageUrl
                        }
                }
            }
        }
        UpdateNotificationManager.checkForUpdates(context)
    }

    var showWhatsNewSheet by remember { mutableStateOf(false) }
    var showFeatureGuideSheet by remember { mutableStateOf(false) }
    var showStarDialog by remember { mutableStateOf(false) }

    LaunchedEffect(
        latestVersionName,
        latestUpdateChannel,
        updateChannel,
        splashDone,
        showWhatsNewSheet,
        showFeatureGuideSheet,
        showStarDialog,
    ) {
        val isCanary =
            BuildConfig.VERSION_NAME.startsWith("canary.") ||
                BuildConfig.NIGHTLY_BUILD_HASH.isNotBlank()
        val expectedChannel = if (isCanary) UpdateChannel.DAILY_NIGHTLY else UpdateChannel.STABLE
        if (
            splashDone &&
            !showWhatsNewSheet &&
            !showFeatureGuideSheet &&
            !showStarDialog &&
            !isUpdateSheetShowing &&
            !bottomSheetPageState.isVisible &&
            BuildConfig.UPDATER_AVAILABLE &&
            latestUpdateChannel == expectedChannel &&
            Updater.isUpdateAvailable(latestVersionName, BuildConfig.VERSION_NAME)
        ) {
            val remindLaterTimestamp = context.dataStore.getAsync(UpdateRemindLaterTimestampKey, 0L)
            val isRemindLaterActive = (System.currentTimeMillis() - remindLaterTimestamp) < 24 * 60 * 60 * 1000L
            if (!isRemindLaterActive) {
                val releaseNotesResult =
                    if (latestUpdateChannel == UpdateChannel.DAILY_NIGHTLY) {
                        Updater.getLatestCanaryReleaseNotes()
                    } else {
                        Updater.getLatestReleaseNotes()
                    }
                releaseNotesResult.onSuccess {
                    releaseNotesState.value = it
                }.onFailure {
                    releaseNotesState.value = null
                }
                latestImageUrl =
                    if (latestUpdateChannel == UpdateChannel.DAILY_NIGHTLY) {
                        Updater.getLatestCanaryReleaseInfo().getOrNull()?.imageUrl
                    } else {
                        Updater.getLatestReleaseInfo().getOrNull()?.imageUrl
                    }
                if (!showWhatsNewSheet && !showFeatureGuideSheet && !showStarDialog && !bottomSheetPageState.isVisible) {
                    isUpdateSheetShowing = true
                    bottomSheetPageState.show(updateSheetContent)
                }
            }
        }
    }

    val showSharePopup by sharePromptViewModel.showPopup.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        delay(3000)

        val (newCount, hasPressed, remindAfter) =
            withContext(Dispatchers.IO) {
                val current = context.dataStore[LaunchCountKey] ?: 0
                val updated = current + 1
                context.dataStore.edit { prefs ->
                    prefs[LaunchCountKey] = updated
                }
                val hp = context.dataStore[HasPressedStarKey] ?: false
                val ra = context.dataStore[RemindAfterKey] ?: 3
                Triple(updated, hp, ra)
            }

        if (!hasPressed && newCount >= remindAfter) {
            var waited = 0L
            val waitStep = 500L
            val maxWait = 30_000L
            while (
                (
                    bottomSheetPageState.isVisible ||
                        sharePromptViewModel.showPopup.value ||
                        showWhatsNewSheet ||
                        showFeatureGuideSheet
                ) && waited < maxWait
            ) {
                delay(waitStep)
                waited += waitStep
            }
            if (!sharePromptViewModel.showPopup.value && !showWhatsNewSheet && !showFeatureGuideSheet) {
                showStarDialog = true
            }
        }
    }

    if (showStarDialog) {
        val deferStarPrompt: () -> Unit = {
            coroutineScope.launch {
                try {
                    val launch = withContext(Dispatchers.IO) { context.dataStore[LaunchCountKey] ?: 0 }
                    withContext(Dispatchers.IO) {
                        context.dataStore.edit { prefs ->
                            prefs[RemindAfterKey] = launch + 20
                        }
                    }
                } catch (e: Exception) {
                    reportException(e)
                } finally {
                    showStarDialog = false
                }
            }
        }

        StarDialog(
            onDismissRequest = deferStarPrompt,
            onSupport = {
                coroutineScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            context.dataStore.edit { prefs ->
                                prefs[HasPressedStarKey] = true
                                prefs[RemindAfterKey] = Int.MAX_VALUE
                            }
                        }
                    } catch (e: Exception) {
                        reportException(e)
                    } finally {
                        showStarDialog = false
                    }
                }
            },
            onLater = deferStarPrompt,
        )
    }

    BottomSheetMenu(
        state = menuState,
        modifier = Modifier.align(Alignment.BottomCenter),
    )

    BottomSheetPage(
        state = bottomSheetPageState,
        modifier = Modifier.align(Alignment.BottomCenter),
    )

    var sharedSong by remember { mutableStateOf<SongItem?>(null) }

    sharedSong?.let { song ->
        playerConnection?.let {
            Dialog(
                onDismissRequest = { sharedSong = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Surface(
                    modifier = Modifier.padding(24.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = AlertDialogDefaults.containerColor,
                    tonalElevation = AlertDialogDefaults.TonalElevation,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        YouTubeSongMenu(
                            song = song,
                            navController = navController,
                            onDismiss = { sharedSong = null },
                        )
                    }
                }
            }
        }
    }

    var lowDataBannerState by remember { mutableStateOf<NetworkBannerUiState>(NetworkBannerUiState.Hidden) }
    LaunchedEffect(Unit) {
        moe.rukamori.archivetune.lowdata.LowDataManager.bannerEvent.collect { banner ->
            lowDataBannerState = banner
            delay(3500)
            lowDataBannerState = NetworkBannerUiState.Hidden
        }
    }
    val effectiveBannerState = if (lowDataBannerState != NetworkBannerUiState.Hidden) lowDataBannerState else networkBannerState

    NetworkStatusBanner(
        state = effectiveBannerState,
        modifier =
            Modifier
                .align(Alignment.TopCenter)
                .padding(
                    top = if (shouldShowTopBar) topInset + AppBarHeight + 8.dp else topInset + 8.dp,
                    start = 16.dp,
                    end = 16.dp,
                ).zIndex(10f),
    )

    pendingBackupRestoreUri?.let { uri ->
        BackupRestoreFromIntentDialog(
            uri = uri,
            onDismiss = onDismissBackupRestore,
        )
    }

    // ── Low Data Mode "Ask Me" Dialog ─────────────────────────────────────
    val showAskMe by moe.rukamori.archivetune.lowdata.LowDataManager.showAskMeDialog.collectAsState()
    val isDualPlaySplitForAskMe = playerConnection?.dualPlayEngine?.state?.value?.splitViewActive == true
    val isBottomSheetOpenForAskMe = bottomSheetPageState.isVisible || menuState.isVisible

    if (showAskMe && !isDualPlaySplitForAskMe && !isBottomSheetOpenForAskMe) {
        moe.rukamori.archivetune.ui.component.DefaultDialog(
            onDismiss = { moe.rukamori.archivetune.lowdata.LowDataManager.onDismissAskMe() },
            title = { Text(stringResource(R.string.slow_network_detected_title)) },
            buttons = {
                TextButton(onClick = { moe.rukamori.archivetune.lowdata.LowDataManager.onDismissAskMe() }) {
                    Text(stringResource(R.string.not_now))
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                androidx.compose.material3.Button(onClick = { moe.rukamori.archivetune.lowdata.LowDataManager.onConfirmAskMe(context) }) {
                    Text(stringResource(R.string.turn_on))
                }
            },
        ) {
            Text(stringResource(R.string.slow_network_detected_desc))
        }
    }

    // ── Beast Mode Speaker / External Audio Prompt Dialog ─────────────────
    val showBeastPrompt by moe.rukamori.archivetune.beastmode.BeastModeManager.showPromptDialog.collectAsState()
    val beastDeviceName by moe.rukamori.archivetune.beastmode.BeastModeManager.promptDeviceName.collectAsState()

    if (showBeastPrompt && !isDualPlaySplitForAskMe && !isBottomSheetOpenForAskMe) {
        moe.rukamori.archivetune.ui.component.DefaultDialog(
            onDismiss = { moe.rukamori.archivetune.beastmode.BeastModeManager.onDismissPrompt() },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.volume_up),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.beast_mode_dialog_title))
                }
            },
            buttons = {
                TextButton(onClick = { moe.rukamori.archivetune.beastmode.BeastModeManager.onDismissPrompt() }) {
                    Text(stringResource(R.string.not_now))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val bandCount = playerConnection?.service?.eqCapabilities?.value?.bandCount ?: 5
                        moe.rukamori.archivetune.beastmode.BeastModeManager.onConfirmPrompt(context, bandCount)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Text(stringResource(R.string.beast_mode_turn_on))
                }
            },
        ) {
            Text(
                stringResource(
                    R.string.beast_mode_dialog_desc,
                    beastDeviceName.ifBlank { stringResource(R.string.beast_mode_speaker) },
                )
            )
        }
    }

    // ── Dual Play Intercept Dialog ─────────────────────────────────────────
    val dualPlayEngine = playerConnection?.dualPlayEngine
    val dualPlayState by (dualPlayEngine?.state ?: flowOf(null)).collectAsState(null)
    val pendingDualQueue = dualPlayState?.pendingInterceptQueue
    if (pendingDualQueue != null) {
        val hasSongB = dualPlayState?.playerBMediaItem != null
        DualPlayInterceptDialog(
            pending = pendingDualQueue,
            hasSongB = hasSongB,
            onAddToDualPlay = { dualPlayEngine?.acceptInterceptAsDualPlay() },
            onAddToSongBQueue = { dualPlayEngine?.addInterceptToDualPlayQueue() },
            onPlayInstead = {
                if (hasSongB) {
                    dualPlayEngine?.replaceSongA()
                } else {
                    dualPlayEngine?.rejectInterceptAndPlay()
                }
            },
            onCancel = { dualPlayEngine?.cancelIntercept() },
        )
    }

    // ── Smart Home Screen Share Prompt ────────────────────────────────────
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val navLifecycleState by (
        navBackStackEntry?.lifecycle?.currentStateFlow
            ?: flowOf(Lifecycle.State.INITIALIZED)
    ).collectAsStateWithLifecycle(initialValue = Lifecycle.State.INITIALIZED)
    val isHomeRoute = currentRoute == Screens.Home.route
    val isHomeResumed = isHomeRoute && navLifecycleState == Lifecycle.State.RESUMED

    val playerUiState by (playerViewModel?.uiState ?: flowOf(PlayerUiState())).collectAsStateWithLifecycle(
        initialValue = PlayerUiState(),
    )
    val isPlayerExpanded = LocalPlayerIsExpanded.current
    val isLyricsActive = playerUiState.isLyricsVisible || playerUiState.isLyricsOverArtwork
    val isQueueVisible = playerUiState.isQueueVisible

    // ── Version-gated "What's New" & Interactive Feature Guide ──────────
    val onboardingCompleted by remember(context) {
        context.dataStore.data.map { it[OnboardingCompletedKey] == true }
    }.collectAsStateWithLifecycle(initialValue = false)
    val lastSeenWhatsNewVersion by remember(context) {
        context.dataStore.data.map { it[LastSeenWhatsNewVersionKey] ?: 0 }
    }.collectAsStateWithLifecycle(initialValue = BuildConfig.VERSION_CODE)
    val openWhatsNewRequest by ReleaseGuideOverlayState.openWhatsNewRequest.collectAsStateWithLifecycle()
    val openFeatureGuideRequest by ReleaseGuideOverlayState.openFeatureGuideRequest.collectAsStateWithLifecycle()
    var lastHandledWhatsNewReq by remember { mutableStateOf(openWhatsNewRequest) }
    var lastHandledFeatureGuideReq by remember { mutableStateOf(openFeatureGuideRequest) }

    LaunchedEffect(showWhatsNewSheet, showFeatureGuideSheet) {
        ReleaseGuideOverlayState.setSheetOpen(showWhatsNewSheet || showFeatureGuideSheet)
    }
    DisposableEffect(Unit) {
        onDispose { ReleaseGuideOverlayState.setSheetOpen(false) }
    }

    LaunchedEffect(openWhatsNewRequest) {
        if (openWhatsNewRequest > lastHandledWhatsNewReq) {
            lastHandledWhatsNewReq = openWhatsNewRequest
            showFeatureGuideSheet = false
            showWhatsNewSheet = true
        }
    }
    LaunchedEffect(openFeatureGuideRequest) {
        if (openFeatureGuideRequest > lastHandledFeatureGuideReq) {
            lastHandledFeatureGuideReq = openFeatureGuideRequest
            showWhatsNewSheet = false
            showFeatureGuideSheet = true
        }
    }

    val isOtherModalActive =
        bottomSheetPageState.isVisible ||
            menuState.isVisible ||
            isUpdateSheetShowing ||
            showStarDialog ||
            pendingBackupRestoreUri != null ||
            showAskMe ||
            showBeastPrompt ||
            pendingDualQueue != null ||
            sharedSong != null ||
            showWhatsNewSheet ||
            showFeatureGuideSheet

    val markWhatsNewSeen: () -> Unit = {
        coroutineScope.launch {
            context.dataStore.edit { prefs ->
                prefs[LastSeenWhatsNewVersionKey] = BuildConfig.VERSION_CODE
            }
        }
    }

    val shouldAutoShowWhatsNew =
        onboardingCompleted &&
            lastSeenWhatsNewVersion < BuildConfig.VERSION_CODE &&
            isHomeRoute &&
            isHomeResumed &&
            splashDone &&
            !isPlayerExpanded &&
            !searchActive &&
            !isOtherModalActive

    LaunchedEffect(shouldAutoShowWhatsNew) {
        if (!shouldAutoShowWhatsNew) return@LaunchedEffect
        delay(450L)
        if (!showWhatsNewSheet && !showFeatureGuideSheet) {
            showWhatsNewSheet = true
        }
    }

    LaunchedEffect(isHomeRoute) {
        sharePromptViewModel.onHomeDestinationChanged(isHome = isHomeRoute)
    }

    val sharePromptContext =
        SharePromptContext(
            isHomeRoute = isHomeRoute,
            isHomeResumed = isHomeResumed,
            isSplashDone = splashDone,
            isPlayerExpanded = isPlayerExpanded,
            isLyricsActive = isLyricsActive,
            isQueueVisible = isQueueVisible,
            isSearchActive = searchActive,
            isOtherModalActive = isOtherModalActive,
        )

    LaunchedEffect(sharePromptContext) {
        if (!sharePromptContext.canPresent) return@LaunchedEffect
        delay(SharePromptConfig.DEFAULT_HOME_SETTLE_DELAY_MS)
        sharePromptViewModel.evaluateAndShowIfEligible(sharePromptContext)
    }

    if (showSharePopup) {
        ShareWithFriendsBottomSheet(
            onShareNow = {
                sharePromptViewModel.onShareNowClicked()
                AppShareHelper.shareApp(context)
            },
            onDismiss = {
                sharePromptViewModel.onDismissed()
            },
        )
    }

    if (showWhatsNewSheet) {
        WhatsNewSheet(
            onOpenQuickGuide = {
                showWhatsNewSheet = false
                markWhatsNewSeen()
                showFeatureGuideSheet = true
            },
            onDismiss = {
                showWhatsNewSheet = false
                markWhatsNewSeen()
            },
        )
    }

    if (showFeatureGuideSheet) {
        FeatureQuickGuideSheet(
            onComplete = {
                showFeatureGuideSheet = false
                coroutineScope.launch {
                    context.dataStore.edit { prefs ->
                        prefs[HasCompletedFeatureGuideKey] = BuildConfig.VERSION_CODE
                    }
                }
            },
            onDismiss = {
                showFeatureGuideSheet = false
                coroutineScope.launch {
                    context.dataStore.edit { prefs ->
                        prefs[HasCompletedFeatureGuideKey] = BuildConfig.VERSION_CODE
                    }
                }
            },
            onResetHints = {
                coroutineScope.launch {
                    context.dataStore.edit { prefs ->
                        prefs[CoachTipLanguageSwitchSeenKey] = false
                        prefs[CoachTipKineticLyricsSeenKey] = false
                        prefs[CoachTipDualPlaySeenKey] = false
                    }
                    Toast.makeText(context, "In-app hints reset", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}

@Composable
private fun BackupRestoreFromIntentDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    viewModel: BackupRestoreViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(BackupCategory.entries.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.restore), null) },
        title = { Text(stringResource(R.string.restore_options_title)) },
        text = {
            Column {
                BackupCategory.entries.forEach { category ->
                    val isChecked = category in selected
                    val labelRes =
                        when (category) {
                            BackupCategory.LIBRARY -> R.string.backup_category_library
                            BackupCategory.ACCOUNT -> R.string.backup_category_account
                            BackupCategory.SETTINGS -> R.string.backup_category_settings
                        }
                    val descRes =
                        when (category) {
                            BackupCategory.LIBRARY -> R.string.backup_category_library_desc
                            BackupCategory.ACCOUNT -> R.string.backup_category_account_desc
                            BackupCategory.SETTINGS -> R.string.backup_category_settings_desc
                        }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = Color.Transparent,
                        onClick = {
                            selected = if (isChecked) selected - category else selected + category
                        },
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 72.dp)
                                    .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(descRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + category else selected - category
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    viewModel.restore(context, uri, selected)
                },
                enabled = selected.isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.action_restore))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
