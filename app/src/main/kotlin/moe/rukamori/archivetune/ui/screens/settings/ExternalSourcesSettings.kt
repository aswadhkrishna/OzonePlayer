/*
 * Ozone Player (2026)
 * Minimalist Settings screen for Stage A External Music Sources (Subsonic / OpenSubsonic / Navidrome).
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.ExternalStreamFormat
import moe.rukamori.archivetune.external.subsonic.SubsonicRepositoryLocator
import moe.rukamori.archivetune.ui.component.GlassDefaults
import moe.rukamori.archivetune.ui.component.GlassScaffold
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.component.PreferenceGroup
import moe.rukamori.archivetune.ui.component.SwitchPreference
import moe.rukamori.archivetune.ui.screens.external.SubsonicConnectSheet
import moe.rukamori.archivetune.ui.settings.SettingsDimensions
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.designsystem.R as DesignR

private val PoppinsFamily = FontFamily(Font(DesignR.font.poppins))
private val CardSurfaceDark = Color(0xFF14161B)
private val EmeraldOk = Color(0xFF00E676)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalSourcesSettings(
    navController: NavController,
) {
    val context = LocalContext.current
    val repository = remember(context) { SubsonicRepositoryLocator.get(context) }
    val state by repository.connectionState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val isDark = isSystemInDarkTheme()

    var showConnectSheet by rememberSaveable { mutableStateOf(false) }

    val cardColor = if (isDark) CardSurfaceDark else MaterialTheme.colorScheme.surfaceContainerLow
    val hairlineBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    if (showConnectSheet) {
        SubsonicConnectSheet(
            initialState = state,
            onTestConnection = repository::testConnection,
            onSave = { displayName, serverUrl, username, password ->
                repository.saveServerConfig(
                    displayName = displayName,
                    serverUrl = serverUrl,
                    username = username,
                    password = password,
                    enableImmediately = true,
                )
            },
            onDisconnect = { repository.disconnectServer() },
            onDismissRequest = { showConnectSheet = false },
        )
    }

    GlassScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.external_sources)) },
                navigationIcon = {
                    IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.back_button_desc),
                        )
                    }
                },
                colors = GlassDefaults.topAppBarColors(),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(top = innerPadding.calculateTopPadding())
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .playerAwareBottomPadding()
                .padding(bottom = SettingsDimensions.ScreenBottomPadding),
        ) {
            // Active Subsonic / Navidrome server summary card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cardColor,
                border = BorderStroke(1.dp, hairlineBorderColor),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.isActive) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                ),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isConfigured) state.effectiveLabel else "No Subsonic Server Connected",
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (state.isConfigured) {
                                    "${ExternalSourceRedactor.redactUrl(state.serverUrl)} • ${state.username}"
                                } else {
                                    "Connect Navidrome, Subsonic, or OpenSubsonic v1.16.1"
                                },
                                fontFamily = PoppinsFamily,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (state.isConfigured) {
                        val telemetryLine = buildString {
                            append(if (state.isLanHttp) "LAN HTTP" else "HTTPS")
                            state.serverType?.let { append(" • $it") }
                            state.serverVersion?.let { append(" $it") }
                            state.lastLatencyMs?.let { append(" • ${it} ms") }
                        }
                        Text(
                            text = telemetryLine,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                                fontSize = 11.sp,
                                color = if (state.isActive) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { showConnectSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (state.isConfigured) {
                                    stringResource(R.string.subsonic_configure_server)
                                } else {
                                    stringResource(R.string.subsonic_add_server)
                                },
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            )
                        }
                        if (state.isActive) {
                            OutlinedButton(
                                onClick = { navController.navigate("subsonic_library") },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, hairlineBorderColor),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = stringResource(R.string.subsonic_browse_library),
                                    fontFamily = PoppinsFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            }

            if (state.isConfigured) {
                PreferenceGroup(title = "Subsonic Playback") {
                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.subsonic_enable_source)) },
                            description = stringResource(R.string.subsonic_enable_source_desc),
                            icon = { Icon(painterResource(DesignR.drawable.ic_sources), null) },
                            checked = state.isEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { repository.setEnabled(enabled) }
                            },
                        )
                    }

                    item {
                        SwitchPreference(
                            title = { Text(stringResource(R.string.subsonic_show_in_search)) },
                            description = stringResource(R.string.subsonic_show_in_search_desc),
                            icon = { Icon(painterResource(R.drawable.ic_search), null) },
                            checked = state.showInSearch,
                            onCheckedChange = { show ->
                                scope.launch { repository.setShowInSearch(show) }
                            },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.subsonic_streaming_format).uppercase(),
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExternalStreamFormat.entries.forEach { fmt ->
                        val selected = fmt == state.format
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else cardColor,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else hairlineBorderColor,
                            ),
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    scope.launch { repository.setStreamFormat(fmt) }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = fmt.label,
                                    fontFamily = PoppinsFamily,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                )
                                Icon(
                                    painter = painterResource(
                                        if (selected) R.drawable.radio_button_checked else R.drawable.radio_button_unchecked,
                                    ),
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
