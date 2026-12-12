/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.state.UpdateState
import moe.rukamori.archivetune.ui.theme.TestThemeWrapper
import moe.rukamori.archivetune.ui.theme.ThemePreviews
import moe.rukamori.archivetune.ui.settings.OzoneUi
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.utils.Updater

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    navController: NavController,
    updateState: UpdateState,
    onClearUpdateBadge: () -> Unit = {},
) {

    val hasUpdate = updateState is UpdateState.SoftUpdate || updateState is UpdateState.CriticalUpdate

    val latestVersionName = when (updateState) {
        is UpdateState.SoftUpdate -> updateState.versionName
        is UpdateState.CriticalUpdate -> updateState.versionName
        else -> BuildConfig.VERSION_NAME
    }


    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val isAndroid12OrLater = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val collapseThresholdPx = remember(density) { with(density) { 96.dp.toPx() } }
    val collapseFraction by remember {
        derivedStateOf {
            if (collapseThresholdPx > 0f) {
                (scrollState.value / collapseThresholdPx).coerceIn(0f, 1f)
            } else {
                0f
            }
        }
    }

    val storagePermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    val notificationPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }

    var isStorageGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, storagePermission) == PackageManager.PERMISSION_GRANTED,
        )
    }

    var isNotificationGranted by remember {
        mutableStateOf(
            notificationPermission == null ||
                ContextCompat.checkSelfPermission(context, notificationPermission) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { result ->
            isStorageGranted = result[storagePermission] == true || isStorageGranted
            if (notificationPermission != null) {
                isNotificationGranted = result[notificationPermission] == true || isNotificationGranted
            }
        }

    val shouldShowPermissionHint = !isStorageGranted || !isNotificationGranted
    var isUpdateDismissed by remember { mutableStateOf(false) }
    var showReportIssueSheet by remember { mutableStateOf(false) }
    val settingsGroups = buildSettingsGroups(
        navController = navController,
        isAndroid12OrLater = isAndroid12OrLater,
        hasUpdate = hasUpdate,
        context = context,
        onOpenReportIssue = { showReportIssueSheet = true },
    )

    var query by rememberSaveable { mutableStateOf("") }
    val trimmedQuery = query.trim()
    val searchResults =
        if (trimmedQuery.isEmpty()) {
            emptyList()
        } else {
            settingsGroups
                .flatMap { it.items }
                .filter { item ->
                    item.title.contains(trimmedQuery, ignoreCase = true) ||
                        (item.subtitle?.contains(trimmedQuery, ignoreCase = true) == true) ||
                        item.keywords.any { it.contains(trimmedQuery, ignoreCase = true) }
                }
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(OzoneUi.Bg),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                    )
                    .verticalScroll(scrollState),
        ) {
            OzoneSettingsHeader(
                query = query,
                onQueryChange = { query = it },
                collapseFraction = collapseFraction,
            )
            Spacer(Modifier.height(16.dp))

            if (hasUpdate && !isUpdateDismissed) {
                SettingsUpdateBanner(
                    latestVersion = latestVersionName,
                    onClick = {
                        if (BuildConfig.DISTRIBUTION == "gms") {
                            navController.navigate("settings/update")
                        } else {
                            val releaseUrl = Updater.getLatestDownloadUrl().ifBlank {
                                "https://github.com/aswadhkrishna/OzonePlayer/releases/latest"
                            }
                            try {
                                uriHandler.openUri(releaseUrl)
                            } catch (_: Exception) {
                                navController.navigate("settings/update")
                            }
                        }
                    },
                    onDismiss = { isUpdateDismissed = true },
                    modifier =
                        Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 20.dp),
                )
            }

            if (shouldShowPermissionHint) {
                SettingsPermissionBanner(
                    onRequestPermission = {
                        val toRequest =
                            buildList {
                                if (!isStorageGranted) add(storagePermission)
                                if (!isNotificationGranted && notificationPermission != null) {
                                    add(notificationPermission)
                                }
                            }
                        if (toRequest.isNotEmpty()) {
                            permissionLauncher.launch(toRequest.toTypedArray())
                        }
                    },
                    modifier =
                        Modifier
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 20.dp),
                )
            }

            if (trimmedQuery.isNotEmpty()) {
                OzoneSectionLabel(
                    text = stringResource(R.string.ozone_search_results),
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp),
                )
                if (searchResults.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ozone_search_empty),
                        color = OzoneUi.TextSecondary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                } else {
                    OzoneSettingsCard(
                        items = searchResults,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            } else {
                settingsGroups.forEachIndexed { groupIndex, group ->
                    OzoneSectionLabel(
                        text = group.title,
                        modifier =
                            Modifier
                                .padding(top = if (groupIndex == 0) 0.dp else 28.dp, bottom = 12.dp)
                                .padding(horizontal = 20.dp),
                    )
                    OzoneSettingsCard(
                        items = group.items,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            Spacer(Modifier.height(playerAwareBottomInset() + SettingsDimensions.ScreenBottomPadding))
        }

        OzoneSettingsTopBar(
            collapseFraction = collapseFraction,
            modifier =
                Modifier.windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
                ),
        )
    }

    if (showReportIssueSheet) {
        ReportIssueSheet(onDismissRequest = { showReportIssueSheet = false })
    }
}

@ThemePreviews
@Composable
private fun SettingsScreenPreview() {
    TestThemeWrapper {
        SettingsScreen(
            navController = androidx.navigation.compose.rememberNavController(),
            updateState = UpdateState.NoUpdate,
            onClearUpdateBadge = {}
        )
    }
}