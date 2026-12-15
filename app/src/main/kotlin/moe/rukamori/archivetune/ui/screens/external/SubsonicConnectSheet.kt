/*
 * Ozone Player (2026)
 * Liquid Glass connection bottom sheet for Subsonic / OpenSubsonic / Navidrome servers.
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.screens.external

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.external.ExternalPingResult
import moe.rukamori.archivetune.external.subsonic.SubsonicClient
import moe.rukamori.archivetune.external.subsonic.SubsonicConnectionState
import moe.rukamori.archivetune.ui.component.liquidBubbleHighlight
import moe.rukamori.archivetune.designsystem.R as DesignR

private val PoppinsFamily = FontFamily(Font(DesignR.font.poppins))
private val OuterSheetDark = Color(0xFF0C0E12)
private val FieldSurfaceDark = Color(0xFF14161B)
private val EmeraldOk = Color(0xFF00E676)
private val AmberWarn = Color(0xFFF59E0B)
private val RedErr = Color(0xFFEF4444)

@Composable
internal fun SubsonicConnectSheet(
    initialState: SubsonicConnectionState,
    onTestConnection: suspend (serverUrl: String, username: String, password: String) -> ExternalPingResult,
    onSave: suspend (displayName: String, serverUrl: String, username: String, password: String) -> Unit,
    onDisconnect: suspend () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()

    var serverLabel by rememberSaveable { mutableStateOf(initialState.serverLabel) }
    var serverUrl by rememberSaveable { mutableStateOf(initialState.serverUrl) }
    var username by rememberSaveable { mutableStateOf(initialState.username) }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    var isTesting by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var pingResult by remember { mutableStateOf<ExternalPingResult?>(null) }

    val trimmedUrl = serverUrl.trim()
    val isLanHttp = remember(trimmedUrl) { SubsonicClient.isLanHttpUrl(trimmedUrl) }
    val isInsecurePublicHttp = remember(trimmedUrl) { SubsonicClient.isInsecurePublicHttpUrl(trimmedUrl) }

    val outerContainerColor = if (isDark) OuterSheetDark else MaterialTheme.colorScheme.surfaceContainerHigh
    val fieldContainerColor = if (isDark) FieldSurfaceDark else MaterialTheme.colorScheme.surfaceContainerLow
    val hairlineBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null,
    ) {
        // Selective Liquid Glass strictly on outer bottom sheet surface.
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 18.dp)
                .navigationBarsPadding()
                .liquidBubbleHighlight(
                    cornerRadiusDp = 28.dp,
                    isDark = isDark,
                    hasTopSheen = true,
                    sheenAlpha = 0.06f,
                ),
            shape = RoundedCornerShape(28.dp),
            color = outerContainerColor,
            border = BorderStroke(1.dp, hairlineBorderColor),
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)),
                )

                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            painter = painterResource(DesignR.drawable.ic_sources),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.subsonic_connect_title),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.subsonic_connect_subtitle),
                                fontFamily = PoppinsFamily,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    HairlineInputField(
                        label = "LABEL",
                        value = serverLabel,
                        onValueChange = { serverLabel = it },
                        placeholder = stringResource(R.string.subsonic_server_label_hint),
                        containerColor = fieldContainerColor,
                        borderColor = hairlineBorderColor,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )

                    HairlineInputField(
                        label = "SERVER URL",
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            pingResult = null
                        },
                        placeholder = stringResource(R.string.subsonic_server_url_hint),
                        containerColor = fieldContainerColor,
                        borderColor = hairlineBorderColor,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                    )

                    if (isLanHttp) {
                        StatusBanner(
                            text = stringResource(R.string.subsonic_lan_http_badge),
                            accentColor = EmeraldOk,
                            containerColor = fieldContainerColor,
                            borderColor = hairlineBorderColor,
                        )
                    } else if (isInsecurePublicHttp) {
                        StatusBanner(
                            text = stringResource(R.string.subsonic_insecure_http_warning),
                            accentColor = AmberWarn,
                            containerColor = fieldContainerColor,
                            borderColor = AmberWarn.copy(alpha = 0.45f),
                        )
                    }

                    HairlineInputField(
                        label = "USERNAME",
                        value = username,
                        onValueChange = {
                            username = it
                            pingResult = null
                        },
                        placeholder = stringResource(R.string.subsonic_username_hint),
                        containerColor = fieldContainerColor,
                        borderColor = hairlineBorderColor,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )

                    HairlineInputField(
                        label = "PASSWORD",
                        value = password,
                        onValueChange = {
                            password = it
                            pingResult = null
                        },
                        placeholder = if (initialState.isConfigured) "Enter password to update or test" else stringResource(R.string.subsonic_password_hint),
                        containerColor = fieldContainerColor,
                        borderColor = hairlineBorderColor,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        trailingContent = {
                            IconButton(
                                onClick = { showPassword = !showPassword },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    painter = painterResource(if (showPassword) R.drawable.lock_open else R.drawable.visibility_off),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                    )

                    pingResult?.let { result ->
                        val statusText = if (result.ok) {
                            buildString {
                                append("OK • ${result.latencyMs} ms")
                                result.serverType?.let { append(" • $it") }
                                result.serverVersion?.let { append(" $it") }
                                if (result.openSubsonic) append(" • OpenSubsonic")
                            }
                        } else {
                            "FAILED • ${result.errorMessage ?: "Connection refused"}"
                        }
                        StatusBanner(
                            text = statusText,
                            accentColor = if (result.ok) EmeraldOk else RedErr,
                            containerColor = fieldContainerColor,
                            borderColor = if (result.ok) EmeraldOk.copy(alpha = 0.4f) else RedErr.copy(alpha = 0.45f),
                            monospace = true,
                        )
                    }

                    val canSubmit = trimmedUrl.isNotEmpty() &&
                        username.trim().isNotEmpty() &&
                        password.isNotEmpty() &&
                        !isTesting &&
                        !isSaving &&
                        !isInsecurePublicHttp

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    isTesting = true
                                    pingResult = onTestConnection(trimmedUrl, username.trim(), password)
                                    isTesting = false
                                }
                            },
                            enabled = trimmedUrl.isNotEmpty() && username.trim().isNotEmpty() && password.isNotEmpty() && !isTesting && !isSaving,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, hairlineBorderColor),
                            modifier = Modifier.weight(1f).height(46.dp),
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = stringResource(R.string.subsonic_test_connection),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }

                        Button(
                            onClick = {
                                scope.launch {
                                    isSaving = true
                                    onSave(serverLabel.trim(), trimmedUrl, username.trim(), password)
                                    isSaving = false
                                    onDismissRequest()
                                }
                            },
                            enabled = canSubmit,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.weight(1f).height(46.dp),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = stringResource(R.string.subsonic_save_connect),
                                fontFamily = PoppinsFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }

                    if (initialState.isConfigured) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    onDisconnect()
                                    onDismissRequest()
                                }
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(
                                text = stringResource(R.string.subsonic_disconnect),
                                fontFamily = PoppinsFamily,
                                fontSize = 13.sp,
                                color = RedErr,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HairlineInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    containerColor: Color,
    borderColor: Color,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            fontFamily = PoppinsFamily,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        visualTransformation = visualTransformation,
                        keyboardOptions = keyboardOptions,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = TextStyle(
                            fontFamily = PoppinsFamily,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (trailingContent != null) {
                    Spacer(Modifier.width(6.dp))
                    trailingContent()
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(
    text: String,
    accentColor: Color,
    containerColor: Color,
    borderColor: Color,
    monospace: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = if (monospace) FontFamily.Monospace else PoppinsFamily,
                    fontFeatureSettings = if (monospace) "tnum" else null,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = accentColor,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
