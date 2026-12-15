/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SharePromptViewModel
@Inject
constructor(
    private val repository: SharePromptRepository,
) : ViewModel() {
    private val _showPopup = MutableStateFlow(false)
    val showPopup: StateFlow<Boolean> = _showPopup.asStateFlow()

    private var isCurrentlyOnHome = false
    private var pendingVisitJob: Job? = null

    fun onHomeDestinationChanged(isHome: Boolean) {
        if (isHome) {
            if (!isCurrentlyOnHome) {
                isCurrentlyOnHome = true
                pendingVisitJob =
                    viewModelScope.launch {
                        repository.recordHomeVisit()
                    }
            }
        } else {
            isCurrentlyOnHome = false
            if (_showPopup.value) {
                _showPopup.value = false
            }
        }
    }

    suspend fun evaluateAndShowIfEligible(promptContext: SharePromptContext): Boolean {
        if (_showPopup.value || !promptContext.canPresent) return false
        pendingVisitJob?.join()
        if (_showPopup.value || !promptContext.canPresent) return false
        val acquired = repository.tryAcquirePopupDisplay(promptContext)
        if (acquired) {
            _showPopup.value = true
        }
        return acquired
    }

    fun onShareNowClicked() {
        _showPopup.value = false
        viewModelScope.launch {
            repository.recordSuccessfulShare(fromPopup = true)
        }
    }

    fun onDismissed() {
        _showPopup.value = false
        viewModelScope.launch {
            repository.recordDismissal()
        }
    }
}
