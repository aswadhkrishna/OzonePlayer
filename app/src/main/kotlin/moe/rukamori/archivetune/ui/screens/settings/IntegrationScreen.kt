/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import moe.rukamori.archivetune.ui.component.GlassDefaults
import moe.rukamori.archivetune.ui.component.GlassScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.LastFMUsernameKey
import moe.rukamori.archivetune.constants.LibreFmEnabledKey
import moe.rukamori.archivetune.constants.LibreFmSessionKey
import moe.rukamori.archivetune.constants.LibreFmUsernameKey
import moe.rukamori.archivetune.constants.ListenBrainzEnabledKey
import moe.rukamori.archivetune.constants.ListenBrainzServerUrlKey
import moe.rukamori.archivetune.constants.ListenBrainzTokenKey
import moe.rukamori.archivetune.scrobbling.LastFmToListenBrainzTransfer
import moe.rukamori.archivetune.scrobbling.LibreFmScrobbler
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.InfoLabel
import moe.rukamori.archivetune.ui.component.PreferenceEntry
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.component.TextFieldDialog
import moe.rukamori.archivetune.ui.theme.ThemePreviews
import moe.rukamori.archivetune.ui.theme.TestThemeWrapper
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.rememberPreference
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import androidx.navigation.compose.rememberNavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntegrationScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (listenBrainzEnabled, onListenBrainzEnabledChange) = rememberPreference(ListenBrainzEnabledKey, false)
    val (listenBrainzToken, onListenBrainzTokenChange) = rememberPreference(ListenBrainzTokenKey, "")
    val (listenBrainzServerUrl, onListenBrainzServerUrlChange) = rememberPreference(ListenBrainzServerUrlKey, ListenBrainzManager.DEFAULT_SERVER_URL)
    val (lastFmUsername) = rememberPreference(LastFMUsernameKey, "")
    val (libreFmEnabled, onLibreFmEnabledChange) = rememberPreference(LibreFmEnabledKey, false)
    val (libreFmUsername, onLibreFmUsernameChange) = rememberPreference(LibreFmUsernameKey, "")
    val (libreFmSession, onLibreFmSessionChange) = rememberPreference(LibreFmSessionKey, "")

    var showListenBrainzTokenEditor = remember { mutableStateOf(false) }
    var showListenBrainzServerEditor by rememberSaveable { mutableStateOf(false) }
    var showLibreFmLoginDialog by rememberSaveable { mutableStateOf(false) }
    var showTransferDialog by rememberSaveable { mutableStateOf(false) }
    val transferState by LastFmToListenBrainzTransfer.state.collectAsState()

    GlassScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.integration)) },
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
            PreferenceGroup(title = stringResource(R.string.general)) {
                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.external_sources)) },
                        description = stringResource(R.string.external_sources_subtitle),
                        icon = { Icon(painterResource(moe.rukamori.archivetune.designsystem.R.drawable.ic_sources), null) },
                        onClick = {
                            navController.navigate("settings/external_sources")
                        },
                        showChevron = true,
                    )
                }
                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.discord_integration)) },
                        icon = { Icon(painterResource(R.drawable.discord), null) },
                        onClick = {
                            navController.navigate("settings/discord")
                        },
                        showChevron = true,
                    )
                }
            }

            PreferenceGroup(title = stringResource(R.string.scrobbling)) {
                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.lastfm_integration)) },
                        icon = { Icon(painterResource(R.drawable.token), null) },
                        onClick = {
                            navController.navigate("settings/lastfm")
                        },
                        showChevron = true,
                    )
                }

                item {
                    SwitchPreference(
                        title = { Text(stringResource(R.string.listenbrainz_scrobbling)) },
                        description = stringResource(R.string.listenbrainz_scrobbling_description),
                        icon = { Icon(painterResource(R.drawable.token), null) },
                        checked = listenBrainzEnabled,
                        onCheckedChange = onListenBrainzEnabledChange,
                    )
                }

                item {
                    PreferenceEntry(
                        title = {
                            Text(
                                if (listenBrainzToken.isBlank()) {
                                    stringResource(
                                        R.string.set_listenbrainz_token,
                                    )
                                } else {
                                    stringResource(R.string.edit_listenbrainz_token)
                                },
                            )
                        },
                        icon = { Icon(painterResource(R.drawable.token), null) },
                        onClick = { showListenBrainzTokenEditor.value = true },
                    )
                }

                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.listenbrainz_server_url)) },
                        description = ListenBrainzManager.normalizeServerUrl(listenBrainzServerUrl),
                        icon = { Icon(painterResource(R.drawable.link), null) },
                        onClick = { showListenBrainzServerEditor = true },
                    )
                }

                item {
                    SwitchPreference(
                        title = { Text(stringResource(R.string.librefm_scrobbling)) },
                        description =
                            if (libreFmUsername.isNotBlank() && libreFmSession.isNotBlank()) {
                                stringResource(R.string.librefm_signed_in_as, libreFmUsername)
                            } else {
                                stringResource(R.string.librefm_scrobbling_desc)
                            },
                        icon = { Icon(painterResource(R.drawable.token), null) },
                        checked = libreFmEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && libreFmSession.isBlank()) {
                                showLibreFmLoginDialog = true
                            } else {
                                onLibreFmEnabledChange(enabled)
                            }
                        },
                    )
                }

                item {
                    PreferenceEntry(
                        title = {
                            Text(
                                if (libreFmSession.isBlank()) {
                                    stringResource(R.string.librefm_sign_in)
                                } else {
                                    stringResource(R.string.librefm_sign_out)
                                },
                            )
                        },
                        description = libreFmUsername.takeIf { it.isNotBlank() },
                        icon = { Icon(painterResource(R.drawable.person), null) },
                        onClick = {
                            if (libreFmSession.isBlank()) {
                                showLibreFmLoginDialog = true
                            } else {
                                onLibreFmSessionChange("")
                                onLibreFmUsernameChange("")
                                onLibreFmEnabledChange(false)
                            }
                        },
                    )
                }

                item {
                    PreferenceEntry(
                        title = { Text(stringResource(R.string.lastfm_to_listenbrainz_transfer)) },
                        description =
                            transferState.message
                                ?: stringResource(R.string.lastfm_to_listenbrainz_transfer_desc),
                        icon = { Icon(painterResource(R.drawable.sync), null) },
                        onClick = { showTransferDialog = true },
                    )
                }
            }
        }
    }

    if (showListenBrainzTokenEditor.value) {
        TextFieldDialog(
            initialTextFieldValue =
                androidx.compose.ui.text.input
                    .TextFieldValue(listenBrainzToken),
            onDone = { data ->
                onListenBrainzTokenChange(data)
                showListenBrainzTokenEditor.value = false
            },
            onDismiss = { showListenBrainzTokenEditor.value = false },
            singleLine = true,
            maxLines = 1,
            isInputValid = {
                it.isNotEmpty()
            },
            extraContent = {
                InfoLabel(text = stringResource(R.string.listenbrainz_scrobbling_description))
            },
        )
    }

    if (showListenBrainzServerEditor) {
        TextFieldDialog(
            initialTextFieldValue =
                androidx.compose.ui.text.input.TextFieldValue(
                    ListenBrainzManager.normalizeServerUrl(listenBrainzServerUrl),
                ),
            onDone = { url ->
                onListenBrainzServerUrlChange(ListenBrainzManager.normalizeServerUrl(url))
                showListenBrainzServerEditor = false
            },
            onDismiss = { showListenBrainzServerEditor = false },
            singleLine = true,
            maxLines = 1,
            isInputValid = { it.trim().isNotBlank() },
            extraContent = {
                InfoLabel(text = stringResource(R.string.listenbrainz_server_url_desc))
            },
        )
    }

    if (showLibreFmLoginDialog) {
        var userDraft by rememberSaveable { mutableStateOf(libreFmUsername) }
        var passDraft by rememberSaveable { mutableStateOf("") }
        var signingIn by remember { mutableStateOf(false) }
        var loginError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!signingIn) showLibreFmLoginDialog = false },
            title = { Text(stringResource(R.string.librefm_sign_in)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = userDraft,
                        onValueChange = { userDraft = it },
                        label = { Text(stringResource(R.string.username)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = passDraft,
                        onValueChange = { passDraft = it },
                        label = { Text(stringResource(R.string.password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (loginError != null) {
                        Text(
                            text = loginError.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !signingIn && userDraft.isNotBlank() && passDraft.isNotBlank(),
                    onClick = {
                        signingIn = true
                        loginError = null
                        scope.launch {
                            val res = LibreFmScrobbler.authenticateMobile(userDraft, passDraft)
                            signingIn = false
                            res
                                .onSuccess { auth ->
                                    onLibreFmUsernameChange(auth.username)
                                    onLibreFmSessionChange(auth.sessionKey)
                                    onLibreFmEnabledChange(true)
                                    showLibreFmLoginDialog = false
                                    Toast.makeText(context, R.string.librefm_connected, Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    loginError = err.message ?: "Authentication failed"
                                }
                        }
                    },
                ) {
                    Text(stringResource(R.string.login))
                }
            },
            dismissButton = {
                TextButton(enabled = !signingIn, onClick = { showLibreFmLoginDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showTransferDialog) {
        var sourceUser by rememberSaveable(lastFmUsername) { mutableStateOf(lastFmUsername) }

        AlertDialog(
            onDismissRequest = { showTransferDialog = false },
            title = { Text(stringResource(R.string.lastfm_to_listenbrainz_transfer)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.lastfm_to_listenbrainz_transfer_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = sourceUser,
                        onValueChange = { sourceUser = it },
                        label = { Text(stringResource(R.string.lastfm_source_username)) },
                        singleLine = true,
                        enabled = !transferState.running,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (transferState.running) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!transferState.message.isNullOrBlank()) {
                        Text(
                            text = transferState.message.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            confirmButton = {
                if (transferState.running) {
                    OutlinedButton(onClick = { LastFmToListenBrainzTransfer.cancel() }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                } else {
                    Button(
                        enabled = sourceUser.isNotBlank() && listenBrainzToken.isNotBlank(),
                        onClick = {
                            LastFmToListenBrainzTransfer.start(
                                lastFmUsername = sourceUser,
                                listenBrainzToken = listenBrainzToken,
                                listenBrainzServerUrl = listenBrainzServerUrl,
                            )
                        },
                    ) {
                        Text(stringResource(R.string.start_transfer))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showTransferDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

@ThemePreviews
@Composable
private fun IntegrationScreenPreview() {
    TestThemeWrapper {
        IntegrationScreen(navController = rememberNavController())
    }
}
