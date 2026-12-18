/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable

enum class CastProtocol {
    CHROMECAST,
    DLNA,
}

sealed interface CastScreenState {
    data object Loading : CastScreenState

    data class Success(
        val uiState: CastUiState,
    ) : CastScreenState

    data object Empty : CastScreenState

    data class Error(
        @StringRes val messageResId: Int,
    ) : CastScreenState
}

@Immutable
data class CastUiState(
    val isAvailable: Boolean,
    val isConnected: Boolean,
    val device: CastDeviceUiModel?,
    val volume: Float,
)

@Immutable
data class CastDeviceUiModel(
    val id: String,
    val name: String,
    val protocol: CastProtocol = CastProtocol.CHROMECAST,
)

enum class CastEmptyReason {
    NO_DEVICES,
    NO_NETWORK,
}

@Immutable
data class CastRouteUiModel(
    val id: String,
    val name: String,
    val protocol: CastProtocol,
    val description: String?,
    val selected: Boolean,
    val enabled: Boolean,
    val connecting: Boolean,
)

sealed interface CastRoutePickerScreenState {
    data object Loading : CastRoutePickerScreenState

    data class Success(
        val routes: List<CastRouteUiModel>,
    ) : CastRoutePickerScreenState

    data class Empty(
        val reason: CastEmptyReason = CastEmptyReason.NO_DEVICES,
    ) : CastRoutePickerScreenState

    data class Error(
        @StringRes val messageResId: Int,
    ) : CastRoutePickerScreenState
}
