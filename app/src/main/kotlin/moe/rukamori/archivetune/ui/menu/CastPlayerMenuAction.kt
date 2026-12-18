/*
 * Ozone Player (2026)
 * Unified Cast & DLNA player menu action shared across `gms` and `foss` flavors.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.menu

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.cast.CastProtocol
import moe.rukamori.archivetune.cast.CastScreenState
import moe.rukamori.archivetune.cast.CastViewModel
import moe.rukamori.archivetune.ui.component.NewAction
import moe.rukamori.archivetune.ui.settings.SettingsDimensions

private val CastActiveTint = Color(0xFF00E676)

@Composable
fun rememberCastPlayerMenuAction(): NewAction? {
    val viewModel: CastViewModel = viewModel()
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val routesState by viewModel.routesState.collectAsStateWithLifecycle()
    val isRoutePickerVisible by viewModel.isRoutePickerVisible.collectAsStateWithLifecycle()
    val castState = (screenState as? CastScreenState.Success)?.uiState ?: return null
    if (!castState.isAvailable) return null

    if (isRoutePickerVisible) {
        CastOutputSheet(
            castState = castState,
            screenState = routesState,
            onDismissRequest = viewModel::hideRoutePicker,
            onStartDiscovery = viewModel::startDiscovery,
            onStopDiscovery = viewModel::stopDiscovery,
            onRouteClick = remember(viewModel) {
                { routeId: String ->
                    if (viewModel.selectRoute(routeId)) {
                        viewModel.hideRoutePicker()
                    }
                }
            },
            onDisconnect = remember(viewModel) {
                {
                    viewModel.disconnect()
                    viewModel.hideRoutePicker()
                }
            },
            onVolumeChange = viewModel::setVolume,
        )
    }

    val text = stringResource(R.string.cast)
    val iconRes = if (castState.device?.protocol == CastProtocol.DLNA) {
        R.drawable.ic_cast_dlna
    } else {
        R.drawable.ic_cast_chromecast
    }
    return NewAction(
        icon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (castState.isConnected) {
                    CastActiveTint
                } else {
                    Color.White.copy(alpha = SettingsDimensions.OzoneRowIconAlpha)
                },
                modifier = Modifier.size(SettingsDimensions.RowIconInnerSize),
            )
        },
        text = text,
        onClick = viewModel::showRoutePicker,
    )
}
