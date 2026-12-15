/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.telemetry.TelemetryRepository
import moe.rukamori.archivetune.telemetry.TelemetryApiClient
import moe.rukamori.archivetune.utils.getManufacturer
import moe.rukamori.archivetune.utils.getModelCategory
import moe.rukamori.archivetune.utils.getScreenCategory
import moe.rukamori.archivetune.utils.getCpuArchitecture
import moe.rukamori.archivetune.utils.getAndroidVersion

@HiltViewModel
class PrivacySettingsViewModel @Inject constructor(
    private val repository: TelemetryRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _consentState = MutableStateFlow<ConsentState>(ConsentState.Loading)
    val consentState = _consentState.asStateFlow()

    private val _deleteState = MutableStateFlow<DeleteState>(DeleteState.Idle)
    val deleteState = _deleteState.asStateFlow()

    init {
        loadConsentState()
    }

    private fun loadConsentState() {
        viewModelScope.launch {
            val enabled = repository.consentCheck()
            _consentState.value = if (enabled) ConsentState.Enabled else ConsentState.Disabled
        }
    }

    fun updateConsent(consented: Boolean) {
        viewModelScope.launch {
            _consentState.value = ConsentState.Loading
            val result = repository.updateConsent(
                consented = consented,
                appVersion = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                androidVersion = context.getAndroidVersion(),
                manufacturer = context.getManufacturer(),
                modelCategory = context.getModelCategory(),
                screenCategory = context.getScreenCategory(),
                cpuArchitecture = context.getCpuArchitecture(),
            )
            when (result) {
                is TelemetryApiClient.Result.Success -> {
                    _consentState.value = if (consented) ConsentState.Enabled else ConsentState.Disabled
                }
                is TelemetryApiClient.Result.Failure -> {
                    _consentState.value = ConsentState.Error(result.message)
                }
                is TelemetryApiClient.Result.NetworkError -> {
                    _consentState.value = ConsentState.Error("network_error")
                }
            }
        }
    }

    fun deleteInstallation() {
        viewModelScope.launch {
            _deleteState.value = DeleteState.Deleting
            val result = repository.deleteInstallation()
            when (result) {
                is TelemetryApiClient.Result.Success -> {
                    _deleteState.value = DeleteState.Success
                    _consentState.value = ConsentState.Disabled
                }
                is TelemetryApiClient.Result.Failure -> {
                    _deleteState.value = DeleteState.Error(result.message)
                }
                is TelemetryApiClient.Result.NetworkError -> {
                    _deleteState.value = DeleteState.Error("network_error")
                }
            }
        }
    }

    fun retryDelete() {
        deleteInstallation()
    }

    sealed interface ConsentState {
        object Enabled : ConsentState
        object Disabled : ConsentState
        object Loading : ConsentState
        data class Error(val message: String) : ConsentState
    }

    sealed interface DeleteState {
        object Idle : DeleteState
        object Deleting : DeleteState
        object Success : DeleteState
        data class Error(val message: String) : DeleteState
    }
}