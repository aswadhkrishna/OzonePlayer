/*
 * Ozone Player (2026)
 * AirPlay-inspired unified Cast & DLNA output bottom sheet.
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package moe.rukamori.archivetune.ui.menu

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.LocalAnimationsDisabled
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.cast.CastEmptyReason
import moe.rukamori.archivetune.cast.CastProtocol
import moe.rukamori.archivetune.cast.CastRoutePickerScreenState
import moe.rukamori.archivetune.cast.CastRouteUiModel
import moe.rukamori.archivetune.cast.CastUiState
import moe.rukamori.archivetune.ui.component.liquidBubbleHighlight
import moe.rukamori.archivetune.ui.theme.LocalDisableAnimations
import kotlin.math.roundToInt
import moe.rukamori.archivetune.designsystem.R as DesignR

private val PoppinsFamily = FontFamily(Font(DesignR.font.poppins))
private val RowSurfaceDark = Color(0xFF14161B)
private val OuterSheetDark = Color(0xFF0C0E12)
private val EmeraldConnected = Color(0xFF00E676)

@Composable
internal fun CastOutputSheet(
    castState: CastUiState,
    screenState: CastRoutePickerScreenState,
    onDismissRequest: () -> Unit,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onRouteClick: (String) -> Unit,
    onDisconnect: () -> Unit,
    onVolumeChange: (Float) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = isSystemInDarkTheme()
    val disableAnimations = LocalAnimationsDisabled.current || LocalDisableAnimations.current

    // Acquire WifiManager.MulticastLock strictly while this sheet is open / scanning.
    DisposableEffect(onStartDiscovery, onStopDiscovery) {
        onStartDiscovery()
        onDispose(onStopDiscovery)
    }

    val outerContainerColor = if (isDark) OuterSheetDark else MaterialTheme.colorScheme.surfaceContainerHigh
    val hairlineBorderColor = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val rowContainerColor = if (isDark) RowSurfaceDark else MaterialTheme.colorScheme.surfaceContainerLow

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        dragHandle = null,
    ) {
        // Selective Liquid Glass applied strictly to the outer sheet surface (zero glass-on-glass on rows).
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
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CastOutputSheetHeader(
                        castState = castState,
                        screenState = screenState,
                        onDismissRequest = onDismissRequest,
                    )

                    CastActiveRouteHeader(
                        castState = castState,
                        screenState = screenState,
                        isDark = isDark,
                        disableAnimations = disableAnimations,
                        hairlineBorderColor = hairlineBorderColor,
                        onDisconnect = onDisconnect,
                        onVolumeChange = onVolumeChange,
                    )

                    CastDiscoveredDeviceSection(
                        screenState = screenState,
                        rowContainerColor = rowContainerColor,
                        hairlineBorderColor = hairlineBorderColor,
                        onRouteClick = onRouteClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun CastOutputSheetHeader(
    castState: CastUiState,
    screenState: CastRoutePickerScreenState,
    onDismissRequest: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(
                if (castState.device?.protocol == CastProtocol.DLNA) {
                    R.drawable.ic_cast_dlna
                } else {
                    R.drawable.ic_cast_chromecast
                },
            ),
            contentDescription = null,
            tint = if (castState.isConnected) EmeraldConnected else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = stringResource(R.string.cast_devices),
                fontFamily = PoppinsFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (castState.isConnected && castState.device != null) {
                    stringResource(R.string.cast_connected_to, castState.device.name)
                } else {
                    screenState.singleLineStatusText()
                },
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
                contentDescription = stringResource(R.string.close_dialog),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun CastActiveRouteHeader(
    castState: CastUiState,
    screenState: CastRoutePickerScreenState,
    isDark: Boolean,
    disableAnimations: Boolean,
    hairlineBorderColor: Color,
    onDisconnect: () -> Unit,
    onVolumeChange: (Float) -> Unit,
) {
    val activeBg = if (isDark) Color.White.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    val isScanning = screenState is CastRoutePickerScreenState.Loading
    val shouldPulse = !disableAnimations && (castState.isConnected || isScanning)

    val pulseAlpha: Float = if (shouldPulse) {
        val transition = rememberInfiniteTransition(label = "castPulse")
        val animated by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "castPulseAlpha",
        )
        animated
    } else {
        1f
    }

    val dotColor = when {
        castState.isConnected -> EmeraldConnected
        isScanning -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(activeBg)
            .liquidBubbleHighlight(
                cornerRadiusDp = 18.dp,
                isDark = isDark,
                hasTopSheen = true,
                sheenAlpha = 0.07f,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Breathing pulse strictly inside graphicsLayer { alpha = ... }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer { alpha = pulseAlpha }
                        .clip(CircleShape)
                        .background(dotColor),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = castState.device?.name ?: stringResource(R.string.cast_sheet_subtitle),
                        fontFamily = PoppinsFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            castState.isConnected && castState.device != null ->
                                "${castState.device.protocol.badgeLabel()} • Active Output"
                            else -> "This Device"
                        },
                        fontFamily = PoppinsFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (castState.isConnected) {
                    TextButton(onClick = onDisconnect) {
                        Text(
                            text = stringResource(R.string.cast_disconnect),
                            fontFamily = PoppinsFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            if (castState.isConnected) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (castState.volume <= 0.01f) R.drawable.volume_off else R.drawable.volume_up,
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Slider(
                        value = castState.volume.coerceIn(0f, 1f),
                        onValueChange = onVolumeChange,
                        modifier = Modifier
                            .weight(1f)
                            .height(24.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = hairlineBorderColor,
                        ),
                    )
                    Text(
                        text = "${(castState.volume.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CastDiscoveredDeviceSection(
    screenState: CastRoutePickerScreenState,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    onRouteClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.cast_available_devices).uppercase(),
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        when (screenState) {
            CastRoutePickerScreenState.Loading -> {
                CastStateRow(
                    title = stringResource(R.string.cast_searching_devices),
                    subtitle = stringResource(R.string.cast_no_devices_desc),
                    rowContainerColor = rowContainerColor,
                    hairlineBorderColor = hairlineBorderColor,
                    showSpinner = true,
                )
            }
            is CastRoutePickerScreenState.Empty -> {
                val (titleRes, descRes) = when (screenState.reason) {
                    CastEmptyReason.NO_DEVICES -> R.string.cast_no_devices to R.string.cast_no_devices_desc
                    CastEmptyReason.NO_NETWORK -> R.string.cast_no_network to R.string.cast_no_network_desc
                }
                CastStateRow(
                    title = stringResource(titleRes),
                    subtitle = stringResource(descRes),
                    rowContainerColor = rowContainerColor,
                    hairlineBorderColor = hairlineBorderColor,
                    showSpinner = false,
                )
            }
            is CastRoutePickerScreenState.Error -> {
                CastStateRow(
                    title = stringResource(screenState.messageResId),
                    subtitle = stringResource(R.string.cast_route_picker_unavailable),
                    rowContainerColor = rowContainerColor,
                    hairlineBorderColor = hairlineBorderColor,
                    showSpinner = false,
                )
            }
            is CastRoutePickerScreenState.Success -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = screenState.routes,
                        key = { it.id },
                        contentType = { "cast_output_device" },
                    ) { route ->
                        val clickHandler = remember(route.id, onRouteClick) { { onRouteClick(route.id) } }
                        CastDeviceHairlineRow(
                            route = route,
                            rowContainerColor = rowContainerColor,
                            hairlineBorderColor = hairlineBorderColor,
                            onClick = clickHandler,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CastDeviceHairlineRow(
    route: CastRouteUiModel,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    onClick: () -> Unit,
) {
    val border = if (route.selected) {
        BorderStroke(1.dp, EmeraldConnected.copy(alpha = 0.55f))
    } else {
        BorderStroke(1.dp, hairlineBorderColor)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = route.enabled && !route.connecting, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = rowContainerColor,
        border = border,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(
                    when (route.protocol) {
                        CastProtocol.CHROMECAST -> R.drawable.ic_cast_chromecast
                        CastProtocol.DLNA -> R.drawable.ic_cast_dlna
                    },
                ),
                contentDescription = null,
                tint = if (route.selected) EmeraldConnected else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = route.name,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        route.selected -> stringResource(R.string.together_connected)
                        route.connecting -> stringResource(R.string.connecting)
                        !route.description.isNullOrBlank() -> route.description
                        else -> stringResource(R.string.cast_available_device)
                    },
                    fontFamily = PoppinsFamily,
                    fontSize = 11.sp,
                    color = if (route.selected) EmeraldConnected else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Monochrome protocol badge
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.White.copy(alpha = 0.05f),
                border = BorderStroke(1.dp, hairlineBorderColor),
            ) {
                Text(
                    text = route.protocol.badgeLabel(),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            if (route.connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else if (route.selected) {
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = EmeraldConnected,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CastStateRow(
    title: String,
    subtitle: String,
    rowContainerColor: Color,
    hairlineBorderColor: Color,
    showSpinner: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = rowContainerColor,
        border = BorderStroke(1.dp, hairlineBorderColor),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showSpinner) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_cast_chromecast),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontFamily = PoppinsFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontFamily = PoppinsFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun CastProtocol.badgeLabel(): String =
    when (this) {
        CastProtocol.CHROMECAST -> "Chromecast"
        CastProtocol.DLNA -> "DLNA"
    }

@Composable
private fun CastRoutePickerScreenState.singleLineStatusText(): String =
    when (this) {
        CastRoutePickerScreenState.Loading -> stringResource(R.string.cast_searching_devices)
        is CastRoutePickerScreenState.Empty -> when (reason) {
            CastEmptyReason.NO_DEVICES -> stringResource(R.string.cast_no_devices)
            CastEmptyReason.NO_NETWORK -> stringResource(R.string.cast_no_network)
        }
        is CastRoutePickerScreenState.Error -> stringResource(messageResId)
        is CastRoutePickerScreenState.Success -> stringResource(R.string.cast_available_device_count, routes.size)
    }
