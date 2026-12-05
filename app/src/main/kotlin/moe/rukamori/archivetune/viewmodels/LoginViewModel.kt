/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.viewmodels

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.rukamori.archivetune.auth.CompleteYouTubeLoginUseCase
import moe.rukamori.archivetune.auth.MissingYouTubeDataSyncIdException
import moe.rukamori.archivetune.auth.SaveYouTubePoTokenUseCase
import moe.rukamori.archivetune.auth.UpdateYouTubeLoginContextUseCase
import moe.rukamori.archivetune.innertube.PlaybackAuthState
import moe.rukamori.archivetune.innertube.YouTubeDestinationCookies
import moe.rukamori.archivetune.innertube.models.YouTubeClient
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

sealed interface LoginScreenState {
    data object Loading : LoginScreenState

    data class Success(
        val account: LoginAccountUiModel,
    ) : LoginScreenState

    data object Empty : LoginScreenState

    data class Error(
        val error: LoginError,
        val canRetryWithCurrentSession: Boolean = false,
        val requiresReauthentication: Boolean = false,
    ) : LoginScreenState
}

@Immutable
data class LoginAccountUiModel(
    val name: String,
    val email: String,
    val channelHandle: String,
    val dataSyncId: String,
)

enum class LoginError {
    MissingDataSyncId,
    TransientFailure,
    InvalidSession,
    SessionResetIncomplete,
}

sealed interface LoginEvent {
    data object Completed : LoginEvent
}

@HiltViewModel
class LoginViewModel
    @Inject
    constructor(
        private val completeYouTubeLogin: CompleteYouTubeLoginUseCase,
        private val updateYouTubeLoginContext: UpdateYouTubeLoginContextUseCase,
        private val saveYouTubePoToken: SaveYouTubePoTokenUseCase,
    ) : ViewModel() {
        private val _screenState = MutableStateFlow<LoginScreenState>(LoginScreenState.Empty)
        val screenState: StateFlow<LoginScreenState> = _screenState.asStateFlow()

        private val _events = Channel<LoginEvent>(Channel.BUFFERED)
        val events = _events.receiveAsFlow()

        private val contextMutex = Mutex()

        private var currentAttemptId: Long = 1L
        private var currentLoginGeneration: Long = 0L
        private var latestVisitorData: String? = null
        private var latestDataSyncId: String? = null
        private var latestPoToken: String? = null
        private var activeCookie: String? = null
        private var activeDestinationCookies: Map<String, String> = emptyMap()
        private var activeCookieAttemptId: Long? = null
        private var completedCookie: String? = null
        private var invalidatedCookie: String? = null
        private var lastFailureError: LoginError? = null
        private var consecutiveTransientRetries: Int = 0
        private var loginJob: Job? = null
        private var contextSyncJob: Job? = null

        /**
         * Starts a fresh WebView authentication attempt, clearing any captured context and cookies
         * from prior attempts so stale values or in-flight callbacks cannot leak across sessions.
         */
        fun beginLoginAttempt(): Long {
            currentAttemptId += 1L
            currentLoginGeneration += 1L
            loginJob?.cancel()
            loginJob = null
            contextSyncJob?.cancel()
            contextSyncJob = null

            latestVisitorData = null
            latestDataSyncId = null
            latestPoToken = null
            activeCookie = null
            activeDestinationCookies = emptyMap()
            activeCookieAttemptId = null
            completedCookie = null
            invalidatedCookie = null
            lastFailureError = null
            consecutiveTransientRetries = 0
            _screenState.value = LoginScreenState.Empty
            return currentAttemptId
        }

        /**
         * Surfaces an explicit error state when scoped WebView cookie cleanup left residual
         * cookies behind so the login flow does not silently proceed on a dirty session.
         */
        fun onSessionResetIncomplete(attemptId: Long = currentAttemptId) {
            if (attemptId != currentAttemptId) return
            currentLoginGeneration += 1L
            loginJob?.cancel()
            loginJob = null
            activeCookie = null
            activeDestinationCookies = emptyMap()
            activeCookieAttemptId = null
            lastFailureError = LoginError.SessionResetIncomplete
            _screenState.value =
                LoginScreenState.Error(
                    error = LoginError.SessionResetIncomplete,
                    canRetryWithCurrentSession = false,
                    requiresReauthentication = true,
                )
        }

        fun onVisitorDataExtracted(
            visitorData: String?,
            attemptId: Long = currentAttemptId,
        ) {
            if (attemptId != currentAttemptId) return
            val normalized = visitorData.normalizeAuthValue() ?: return
            latestVisitorData = normalized
            enqueueContextSync(attemptId = attemptId, visitorData = normalized)
        }

        fun onDataSyncIdExtracted(
            dataSyncId: String?,
            attemptId: Long = currentAttemptId,
        ) {
            if (attemptId != currentAttemptId) return
            val normalized = dataSyncId.normalizeDataSyncId() ?: return
            val currentState = _screenState.value
            if (currentState is LoginScreenState.Success && currentState.account.dataSyncId != normalized) return

            latestDataSyncId = normalized
            enqueueContextSync(attemptId = attemptId, dataSyncId = normalized)

            val cookie = activeCookie
            if (
                currentState is LoginScreenState.Error &&
                currentState.error == LoginError.MissingDataSyncId &&
                activeCookieAttemptId == attemptId &&
                cookie != null &&
                cookie != invalidatedCookie &&
                hasYouTubeLoginCookie(cookie) &&
                loginJob?.isActive != true
            ) {
                startLogin(
                    attemptId = attemptId,
                    normalizedCookie = cookie,
                    destinationCookies = activeDestinationCookies,
                )
            }
        }

        fun onPoTokenExtracted(
            poToken: String?,
            attemptId: Long = currentAttemptId,
        ) {
            if (attemptId != currentAttemptId) return
            val normalized = poToken.normalizeAuthValue() ?: return
            latestPoToken = normalized
            enqueueContextSync(attemptId = attemptId, poToken = normalized)
        }

        /**
         * Atomically associates extracted YouTube page context and destination-scoped cookies with
         * [attemptId] before starting login completion, preventing cookie capture from racing ahead
         * of visitorData / dataSyncId extraction.
         */
        fun onYouTubeContextAndCookiesCaptured(
            attemptId: Long,
            cookie: String?,
            visitorData: String? = null,
            dataSyncId: String? = null,
            poToken: String? = null,
            destinationCookies: Map<String, String> = emptyMap(),
        ) {
            if (attemptId != currentAttemptId) return

            val normalizedVisitor = visitorData.normalizeAuthValue()
            val normalizedDataSyncId = dataSyncId.normalizeDataSyncId()
            val normalizedPoToken = poToken.normalizeAuthValue()

            if (normalizedVisitor != null) {
                latestVisitorData = normalizedVisitor
            }
            if (normalizedDataSyncId != null) {
                val currentState = _screenState.value
                if (currentState !is LoginScreenState.Success || currentState.account.dataSyncId == normalizedDataSyncId) {
                    latestDataSyncId = normalizedDataSyncId
                }
            }
            if (normalizedPoToken != null) {
                latestPoToken = normalizedPoToken
            }

            onCookiesCaptured(
                cookie = cookie,
                attemptId = attemptId,
                destinationCookies = destinationCookies,
            )
        }

        fun onCookiesCaptured(
            cookie: String?,
            attemptId: Long = currentAttemptId,
            destinationCookies: Map<String, String> = emptyMap(),
        ) {
            if (attemptId != currentAttemptId) return

            val normalizedDestinations = YouTubeDestinationCookies.normalizeDestinationMap(destinationCookies)
            val resolvedPrimaryCookie =
                if (normalizedDestinations.isNotEmpty()) {
                    normalizedDestinations[YouTubeClient.ORIGIN_YOUTUBE_MUSIC].normalizeAuthValue()
                } else {
                    cookie.normalizeAuthValue()
                } ?: return

            if (!hasYouTubeLoginCookie(resolvedPrimaryCookie)) return
            if (completedCookie == resolvedPrimaryCookie && activeDestinationCookies == normalizedDestinations) return
            if (invalidatedCookie == resolvedPrimaryCookie) return

            if (
                loginJob?.isActive == true &&
                activeCookie == resolvedPrimaryCookie &&
                activeDestinationCookies == normalizedDestinations &&
                activeCookieAttemptId == attemptId
            ) {
                return
            }
            if (
                _screenState.value is LoginScreenState.Error &&
                activeCookie == resolvedPrimaryCookie &&
                activeDestinationCookies == normalizedDestinations &&
                activeCookieAttemptId == attemptId
            ) {
                // Avoid auto-retrying the same failing cookie on repeated page events;
                // user must explicitly retry or re-authenticate.
                return
            }

            activeCookie = resolvedPrimaryCookie
            activeDestinationCookies = normalizedDestinations
            activeCookieAttemptId = attemptId
            lastFailureError = null
            consecutiveTransientRetries = 0
            startLogin(
                attemptId = attemptId,
                normalizedCookie = resolvedPrimaryCookie,
                destinationCookies = normalizedDestinations,
            )
        }

        /**
         * Retries completing login with the current session only when the previous failure was
         * transient or missing dataSyncId and the retry limit has not been reached.
         *
         * Returns `false` when the session is invalid/expired or retries are exhausted, signalling
         * that the UI must guide the user through a clean WebView re-authentication.
         */
        fun retryLogin(): Boolean {
            if (loginJob?.isActive == true) return true
            if (completedCookie != null && _screenState.value is LoginScreenState.Success) return true

            val currentFailure = lastFailureError
            if (currentFailure == LoginError.InvalidSession || currentFailure == LoginError.SessionResetIncomplete) {
                return false
            }

            val cookie = activeCookie?.takeIf(::hasYouTubeLoginCookie)
            if (
                cookie == null ||
                cookie == invalidatedCookie ||
                activeCookieAttemptId != currentAttemptId
            ) {
                return false
            }

            if (consecutiveTransientRetries >= MAX_TRANSIENT_RETRIES) {
                _screenState.value =
                    LoginScreenState.Error(
                        error = currentFailure ?: LoginError.TransientFailure,
                        canRetryWithCurrentSession = false,
                        requiresReauthentication = true,
                    )
                return false
            }

            consecutiveTransientRetries += 1
            startLogin(
                attemptId = currentAttemptId,
                normalizedCookie = cookie,
                destinationCookies = activeDestinationCookies,
            )
            return true
        }

        private fun enqueueContextSync(
            attemptId: Long,
            visitorData: String? = null,
            dataSyncId: String? = null,
            poToken: String? = null,
        ) {
            if (visitorData == null && dataSyncId == null && poToken == null) return
            contextSyncJob =
                viewModelScope.launch {
                    contextMutex.withLock {
                        if (attemptId != currentAttemptId) return@withLock
                        if (visitorData != null || dataSyncId != null) {
                            updateYouTubeLoginContext(
                                visitorData = visitorData,
                                dataSyncId = dataSyncId,
                            )
                        }
                        if (poToken != null) {
                            saveYouTubePoToken(poToken)
                        }
                    }
                }
        }

        private fun startLogin(
            attemptId: Long,
            normalizedCookie: String,
            destinationCookies: Map<String, String>,
        ) {
            loginJob?.cancel()
            val generation = ++currentLoginGeneration
            if (!isCurrentExecution(attemptId, generation)) return
            _screenState.value = LoginScreenState.Loading

            val snapshotVisitorData = latestVisitorData
            val snapshotDataSyncId = latestDataSyncId
            val snapshotPoToken = latestPoToken
            val snapshotDestinations = destinationCookies

            loginJob =
                viewModelScope.launch {
                    if (!isCurrentExecution(attemptId, generation)) return@launch

                    // Persist extracted context in a deterministic order before completing login.
                    contextMutex.withLock {
                        if (!isCurrentExecution(attemptId, generation)) return@launch
                        if (snapshotVisitorData != null || snapshotDataSyncId != null) {
                            updateYouTubeLoginContext(
                                visitorData = snapshotVisitorData,
                                dataSyncId = snapshotDataSyncId,
                            )
                        }
                        if (snapshotPoToken != null) {
                            saveYouTubePoToken(snapshotPoToken)
                        }
                    }

                    if (!isCurrentExecution(attemptId, generation)) return@launch

                    val loginResult =
                        if (snapshotDestinations.isNotEmpty()) {
                            completeYouTubeLogin(
                                cookie = normalizedCookie,
                                visitorData = snapshotVisitorData,
                                dataSyncId = snapshotDataSyncId,
                                destinationCookies = snapshotDestinations,
                            )
                        } else {
                            completeYouTubeLogin(
                                cookie = normalizedCookie,
                                visitorData = snapshotVisitorData,
                                dataSyncId = snapshotDataSyncId,
                            )
                        }

                    loginResult.onSuccess { session ->
                        if (!isCurrentExecution(attemptId, generation)) return@onSuccess
                        completedCookie = normalizedCookie
                        invalidatedCookie = null
                        lastFailureError = null
                        consecutiveTransientRetries = 0
                        latestVisitorData = session.authState.visitorData
                        latestDataSyncId = session.authState.dataSyncId
                        _screenState.value =
                            LoginScreenState.Success(
                                LoginAccountUiModel(
                                    name = session.accountName,
                                    email = session.accountEmail,
                                    channelHandle = session.accountChannelHandle,
                                    dataSyncId = session.authState.dataSyncId.orEmpty(),
                                ),
                            )
                        _events.send(LoginEvent.Completed)
                    }.onFailure { throwable ->
                        if (throwable is CancellationException) throw throwable
                        if (!isCurrentExecution(attemptId, generation)) return@onFailure

                        val classifiedError = classifyLoginFailure(throwable)
                        lastFailureError = classifiedError
                        if (classifiedError == LoginError.InvalidSession) {
                            invalidatedCookie = normalizedCookie
                            activeCookie = null
                            activeDestinationCookies = emptyMap()
                        }

                        val canRetry =
                            (classifiedError == LoginError.TransientFailure || classifiedError == LoginError.MissingDataSyncId) &&
                                activeCookie != null &&
                                consecutiveTransientRetries < MAX_TRANSIENT_RETRIES
                        val requiresReauth = !canRetry

                        Timber.w(
                            "Failed to complete YouTube login: %s (%s)",
                            classifiedError,
                            throwable::class.java.simpleName,
                        )
                        _screenState.value =
                            LoginScreenState.Error(
                                error = classifiedError,
                                canRetryWithCurrentSession = canRetry,
                                requiresReauthentication = requiresReauth,
                            )
                    }
                }
        }

        private fun isCurrentExecution(
            attemptId: Long,
            generation: Long,
        ): Boolean = attemptId == currentAttemptId && generation == currentLoginGeneration

        companion object {
            internal const val MAX_TRANSIENT_RETRIES = 3

            internal fun classifyLoginFailure(throwable: Throwable): LoginError {
                if (throwable is MissingYouTubeDataSyncIdException) {
                    val cause = throwable.cause ?: return LoginError.MissingDataSyncId
                    return classifyCauseChain(cause, defaultFallback = LoginError.MissingDataSyncId)
                }
                return classifyCauseChain(throwable, defaultFallback = LoginError.InvalidSession)
            }

            private fun classifyCauseChain(
                throwable: Throwable,
                defaultFallback: LoginError,
            ): LoginError {
                val chain = generateSequence(throwable) { it.cause }.take(12).toList()

                for (node in chain) {
                    if (node is ResponseException) {
                        val statusCode = node.response.status.value
                        return when {
                            statusCode == 408 || statusCode == 429 || statusCode in 500..599 ->
                                LoginError.TransientFailure
                            statusCode in 400..499 ->
                                LoginError.InvalidSession
                            else -> LoginError.TransientFailure
                        }
                    }
                }

                if (chain.any { it is HttpRequestTimeoutException || it is IOException }) {
                    return LoginError.TransientFailure
                }

                if (chain.any { it is IllegalStateException || it is IllegalArgumentException }) {
                    val messages = chain.mapNotNull { it.message?.lowercase() }
                    val isExplicitAuthFailure =
                        messages.any { msg ->
                            msg.contains("not be logged in") ||
                                msg.contains("login cookie is missing") ||
                                msg.contains("unauthorized") ||
                                msg.contains("unauthenticated") ||
                                msg.contains("invalid session") ||
                                msg.contains("expired")
                        }
                    if (isExplicitAuthFailure) {
                        return LoginError.InvalidSession
                    }
                }

                return defaultFallback
            }
        }
    }

private fun String?.normalizeAuthValue(): String? {
    val trimmed = this?.trim()
    return trimmed?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

private fun String?.normalizeDataSyncId(): String? = PlaybackAuthState(dataSyncId = this).normalized().dataSyncId
