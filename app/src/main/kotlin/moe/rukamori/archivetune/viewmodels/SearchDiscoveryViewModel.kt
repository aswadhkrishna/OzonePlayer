/*
 * ArchiveTune (2026)
 * Â© Rukamori â€” github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.viewmodels

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.search.LoadSearchDiscoveryUseCase
import moe.rukamori.archivetune.search.SearchDiscoveryUiModel
import moe.rukamori.archivetune.utils.reportException
import timber.log.Timber
import java.io.IOException
import java.net.UnknownHostException
import javax.inject.Inject

internal data class SearchDiscoveryErrorDisplay(
    val title: String,
    val details: String? = null,
)

internal fun isHttpUnauthorizedError(throwable: Throwable): Boolean {
    var current: Throwable? = throwable
    var depth = 0
    while (current != null && depth < 6) {
        if (current is ClientRequestException && current.response.status == HttpStatusCode.Unauthorized) {
            return true
        }
        val msg = current.message.orEmpty()
        if (msg.contains("UNAUTHENTICATED", ignoreCase = true) ||
            Regex("""\b401\b""").containsMatchIn(msg)
        ) {
            return true
        }
        current = current.cause
        depth++
    }
    return false
}

internal fun formatSearchDiscoveryError(throwable: Throwable): SearchDiscoveryErrorDisplay =
    when {
        isHttpUnauthorizedError(throwable) ->
            SearchDiscoveryErrorDisplay(
                title = "Couldn't load Explore right now",
                details = "Session expired — sign in again or retry",
            )
        throwable is UnknownHostException || throwable is IOException ->
            SearchDiscoveryErrorDisplay(
                title = "Couldn't load Explore right now",
                details = "Check your internet connection and retry",
            )
        else ->
            SearchDiscoveryErrorDisplay(
                title = "Couldn't load Explore right now",
                details = null,
            )
    }

sealed interface SearchDiscoveryScreenState {
    data object Loading : SearchDiscoveryScreenState

    data class Success(
        val data: SearchDiscoveryUiModel,
    ) : SearchDiscoveryScreenState

    data object Empty : SearchDiscoveryScreenState

    data class Error(
        @StringRes val messageResId: Int,
        val details: String? = null,
        val friendlyTitle: String? = null,
    ) : SearchDiscoveryScreenState
}

enum class SearchDiscoveryTab {
    EXPLORE,
    SUGGESTIONS,
}

@HiltViewModel
class SearchDiscoveryViewModel
    @Inject
    constructor(
        private val loadSearchDiscovery: LoadSearchDiscoveryUseCase,
    ) : ViewModel() {
        private val _state = MutableStateFlow<SearchDiscoveryScreenState>(SearchDiscoveryScreenState.Loading)
        val state: StateFlow<SearchDiscoveryScreenState> = _state.asStateFlow()

        private val _selectedTab = MutableStateFlow(SearchDiscoveryTab.EXPLORE)
        val selectedTab: StateFlow<SearchDiscoveryTab> = _selectedTab.asStateFlow()

        private var loadJob: Job? = null

        init {
            load()
        }

        fun selectTab(tab: SearchDiscoveryTab) {
            _selectedTab.value = tab
        }

        fun retry() {
            load(force = true)
        }

        private fun load(force: Boolean = false) {
            if (!force && loadJob?.isActive == true) return
            loadJob?.cancel()
            _state.value = SearchDiscoveryScreenState.Loading
            loadJob =
                viewModelScope.launch {
                    _state.value =
                        try {
                            loadSearchDiscovery()
                                .fold(
                                    onSuccess = { data ->
                                        if (data.isEmpty) {
                                            SearchDiscoveryScreenState.Empty
                                        } else {
                                            SearchDiscoveryScreenState.Success(data)
                                        }
                                    },
                                    onFailure = { throwable ->
                                        Timber.w(throwable, "SearchDiscoveryViewModel: loadSearchDiscovery failed")
                                        reportException(throwable)
                                        val formatted = formatSearchDiscoveryError(throwable)
                                        SearchDiscoveryScreenState.Error(
                                            messageResId = R.string.error_unknown,
                                            details = formatted.details,
                                            friendlyTitle = formatted.title,
                                        )
                                    },
                                )
                        } catch (throwable: Throwable) {
                            if (throwable is CancellationException) throw throwable
                            Timber.w(throwable, "SearchDiscoveryViewModel: exception in load")
                            reportException(throwable)
                            val formatted = formatSearchDiscoveryError(throwable)
                            SearchDiscoveryScreenState.Error(
                                messageResId = R.string.error_unknown,
                                details = formatted.details,
                                friendlyTitle = formatted.title,
                            )
                        }
                }
        }
    }
