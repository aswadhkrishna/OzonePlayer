/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.viewmodels

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.rukamori.archivetune.auth.CompleteYouTubeLoginUseCase
import moe.rukamori.archivetune.auth.MissingYouTubeDataSyncIdException
import moe.rukamori.archivetune.auth.SaveYouTubePoTokenUseCase
import moe.rukamori.archivetune.auth.UpdateYouTubeLoginContextUseCase
import moe.rukamori.archivetune.auth.YouTubeLoginSession
import moe.rukamori.archivetune.innertube.PlaybackAuthState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private val completeYouTubeLogin: CompleteYouTubeLoginUseCase = mockk()
    private val updateYouTubeLoginContext: UpdateYouTubeLoginContextUseCase = mockk(relaxed = true)
    private val saveYouTubePoToken: SaveYouTubePoTokenUseCase = mockk(relaxed = true)

    private lateinit var viewModel: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel =
            LoginViewModel(
                completeYouTubeLogin = completeYouTubeLogin,
                updateYouTubeLoginContext = updateYouTubeLoginContext,
                saveYouTubePoToken = saveYouTubePoToken,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun validSession(
        cookie: String = "SAPISID=placeholder-cookie",
        visitorData: String? = "placeholder-visitor",
        dataSyncId: String = "placeholder-datasync",
    ): YouTubeLoginSession =
        YouTubeLoginSession(
            authState =
                PlaybackAuthState(
                    cookie = cookie,
                    visitorData = visitorData,
                    dataSyncId = dataSyncId,
                ),
            accountName = "Test User",
            accountEmail = "user@example.test",
            accountChannelHandle = "@testuser",
        )

    private fun serverError(status: HttpStatusCode): ServerResponseException {
        val response = mockk<HttpResponse>(relaxed = true)
        every { response.status } returns status
        val exception = mockk<ServerResponseException>(relaxed = true)
        every { exception.response } returns response
        every { exception.cause } returns null
        return exception
    }

    private fun clientError(status: HttpStatusCode): ClientRequestException {
        val response = mockk<HttpResponse>(relaxed = true)
        every { response.status } returns status
        val exception = mockk<ClientRequestException>(relaxed = true)
        every { exception.response } returns response
        every { exception.cause } returns null
        return exception
    }

    @Test
    fun transientServerAndNetworkFailures_allowRetryAndRecover() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            coEvery { completeYouTubeLogin(any(), any(), any()) } returnsMany
                listOf(
                    Result.failure(serverError(HttpStatusCode.InternalServerError)),
                    Result.failure(IOException("Connection reset")),
                    Result.success(validSession()),
                )

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=placeholder-cookie",
                visitorData = "placeholder-visitor",
                dataSyncId = "placeholder-datasync",
            )
            advanceUntilIdle()

            val firstError = viewModel.screenState.value as LoginScreenState.Error
            assertEquals(LoginError.TransientFailure, firstError.error)
            assertTrue(firstError.canRetryWithCurrentSession)
            assertFalse(firstError.requiresReauthentication)

            assertTrue(viewModel.retryLogin())
            advanceUntilIdle()

            val secondError = viewModel.screenState.value as LoginScreenState.Error
            assertEquals(LoginError.TransientFailure, secondError.error)
            assertTrue(secondError.canRetryWithCurrentSession)

            assertTrue(viewModel.retryLogin())
            advanceUntilIdle()

            assertTrue(viewModel.screenState.value is LoginScreenState.Success)
            assertEquals(LoginEvent.Completed, viewModel.events.first())
        }

    @Test
    fun transientRetries_stopAtLimitToPreventRetryLoops() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            coEvery { completeYouTubeLogin(any(), any(), any()) } returns
                Result.failure(HttpRequestTimeoutException("accounts_list", 15_000L))

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=placeholder-cookie",
                dataSyncId = "placeholder-datasync",
            )
            advanceUntilIdle()

            repeat(LoginViewModel.MAX_TRANSIENT_RETRIES) {
                assertTrue(viewModel.retryLogin())
                advanceUntilIdle()
            }

            val exhaustedState = viewModel.screenState.value as LoginScreenState.Error
            assertEquals(LoginError.TransientFailure, exhaustedState.error)
            assertFalse(exhaustedState.canRetryWithCurrentSession)
            assertTrue(exhaustedState.requiresReauthentication)
            assertFalse(viewModel.retryLogin())
        }

    @Test
    fun invalidOrExpiredSession_promptsReauthenticationWithoutRetryingCookie() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            coEvery { completeYouTubeLogin(any(), any(), any()) } returns
                Result.failure(clientError(HttpStatusCode.Unauthorized))

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=expired-cookie",
                dataSyncId = "placeholder-datasync",
            )
            advanceUntilIdle()

            val errorState = viewModel.screenState.value as LoginScreenState.Error
            assertEquals(LoginError.InvalidSession, errorState.error)
            assertFalse(errorState.canRetryWithCurrentSession)
            assertTrue(errorState.requiresReauthentication)

            // Retry must refuse to reuse the invalidated cookie.
            assertFalse(viewModel.retryLogin())
            advanceUntilIdle()

            coVerify(exactly = 1) { completeYouTubeLogin(any(), any(), any()) }
        }

    @Test
    fun unauthenticatedAccountMenuResponse_classifiesAsInvalidSession() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            coEvery { completeYouTubeLogin(any(), any(), any()) } returns
                Result.failure(IllegalStateException("Failed to get account info - user may not be logged in"))

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=stale-cookie",
                dataSyncId = "placeholder-datasync",
            )
            advanceUntilIdle()

            val errorState = viewModel.screenState.value as LoginScreenState.Error
            assertEquals(LoginError.InvalidSession, errorState.error)
            assertFalse(errorState.canRetryWithCurrentSession)
            assertTrue(errorState.requiresReauthentication)
            assertFalse(viewModel.retryLogin())
        }

    @Test
    fun missingRequiredLoginCookies_areIgnoredAndDoNotStartLogin() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()

            viewModel.onCookiesCaptured("PREF=tz=UTC; VISITOR_INFO1_LIVE=anon", attemptId)
            viewModel.onCookiesCaptured("SAPISID=   ", attemptId)
            advanceUntilIdle()

            assertEquals(LoginScreenState.Empty, viewModel.screenState.value)
            coVerify(exactly = 0) { completeYouTubeLogin(any(), any(), any()) }
        }

    @Test
    fun concurrentRetryCalls_doNotStartDuplicateLoginJobs() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            val retryGate = CompletableDeferred<Result<YouTubeLoginSession>>()
            var callCount = 0

            coEvery { completeYouTubeLogin(any(), any(), any()) } coAnswers {
                if (callCount++ == 0) {
                    Result.failure(serverError(HttpStatusCode.ServiceUnavailable))
                } else {
                    retryGate.await()
                }
            }

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=placeholder-cookie",
                dataSyncId = "placeholder-datasync",
            )
            advanceUntilIdle()

            assertTrue(viewModel.retryLogin())
            assertTrue(viewModel.retryLogin())
            assertTrue(viewModel.retryLogin())
            testScheduler.runCurrent()
            assertTrue(viewModel.screenState.value is LoginScreenState.Loading)

            retryGate.complete(Result.success(validSession()))
            advanceUntilIdle()

            assertTrue(viewModel.screenState.value is LoginScreenState.Success)
            // 1 initial attempt + 1 retry (not 3 duplicate retries)
            coVerify(exactly = 2) { completeYouTubeLogin(any(), any(), any()) }
        }

    @Test
    fun oldAttemptCallbacksAndInFlightResult_cannotCompleteNewerAttempt() =
        runTest(testDispatcher) {
            val attempt1 = viewModel.beginLoginAttempt()
            val attempt1Deferred = CompletableDeferred<Result<YouTubeLoginSession>>()
            coEvery { completeYouTubeLogin("SAPISID=old-cookie", any(), any()) } coAnswers {
                attempt1Deferred.await()
            }

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attempt1,
                cookie = "SAPISID=old-cookie",
                visitorData = "old-visitor",
                dataSyncId = "old-datasync",
            )
            testScheduler.runCurrent()
            assertTrue(viewModel.screenState.value is LoginScreenState.Loading)

            // User starts a fresh re-authentication attempt before attempt 1 returns.
            val attempt2 = viewModel.beginLoginAttempt()
            assertEquals(LoginScreenState.Empty, viewModel.screenState.value)

            // Late callbacks from old WebView attempt 1 are ignored.
            viewModel.onVisitorDataExtracted("stale-visitor", attemptId = attempt1)
            viewModel.onDataSyncIdExtracted("stale-datasync", attemptId = attempt1)
            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attempt1,
                cookie = "SAPISID=late-old-cookie",
                visitorData = "late-old-visitor",
                dataSyncId = "late-old-datasync",
            )

            // Even if attempt 1's suspended request completes, it must not complete attempt 2.
            attempt1Deferred.complete(Result.success(validSession(cookie = "SAPISID=old-cookie")))
            advanceUntilIdle()

            assertEquals(LoginScreenState.Empty, viewModel.screenState.value)

            // Now attempt 2 captures its own fresh context (must NOT inherit attempt 1's visitorData/dataSyncId).
            coEvery { completeYouTubeLogin("SAPISID=new-cookie", null, "new-datasync") } returns
                Result.success(validSession(cookie = "SAPISID=new-cookie", visitorData = null, dataSyncId = "new-datasync"))

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attempt2,
                cookie = "SAPISID=new-cookie",
                visitorData = null,
                dataSyncId = "new-datasync",
            )
            advanceUntilIdle()

            val success = viewModel.screenState.value as LoginScreenState.Success
            assertEquals("new-datasync", success.account.dataSyncId)
            coVerify(exactly = 1) { completeYouTubeLogin("SAPISID=new-cookie", null, "new-datasync") }
        }

    @Test
    fun contextPersistence_runsPredictablyBeforeLoginCompletion() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            coEvery { completeYouTubeLogin(any(), any(), any()) } returns Result.success(validSession())

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=placeholder-cookie",
                visitorData = "placeholder-visitor",
                dataSyncId = "placeholder-datasync",
                poToken = "placeholder-po",
            )
            advanceUntilIdle()

            coVerifyOrder {
                updateYouTubeLoginContext(visitorData = "placeholder-visitor", dataSyncId = "placeholder-datasync")
                saveYouTubePoToken("placeholder-po")
                completeYouTubeLogin(
                    cookie = "SAPISID=placeholder-cookie",
                    visitorData = "placeholder-visitor",
                    dataSyncId = "placeholder-datasync",
                )
            }
        }

    @Test
    fun missingDataSyncIdWithTransientCause_isClassifiedAsTransient() {
        val transientMissing = MissingYouTubeDataSyncIdException(serverError(HttpStatusCode.InternalServerError))
        assertEquals(LoginError.TransientFailure, LoginViewModel.classifyLoginFailure(transientMissing))

        val plainMissing = MissingYouTubeDataSyncIdException(IllegalStateException("Failed to get YouTube DataSyncId"))
        assertEquals(LoginError.MissingDataSyncId, LoginViewModel.classifyLoginFailure(plainMissing))
    }

    @Test
    fun incompleteSessionReset_surfacesErrorAndBlocksRetryWithCurrentSession() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()
            viewModel.onSessionResetIncomplete(attemptId)

            val errorState = viewModel.screenState.value as LoginScreenState.Error
            assertEquals(LoginError.SessionResetIncomplete, errorState.error)
            assertFalse(errorState.canRetryWithCurrentSession)
            assertTrue(errorState.requiresReauthentication)
            assertFalse(viewModel.retryLogin())

            // Stale attemptId cannot clobber a newer clean attempt.
            val newerAttempt = viewModel.beginLoginAttempt()
            assertEquals(LoginScreenState.Empty, viewModel.screenState.value)
            viewModel.onSessionResetIncomplete(attemptId)
            assertEquals(LoginScreenState.Empty, viewModel.screenState.value)
            viewModel.onSessionResetIncomplete(newerAttempt)
            assertTrue(viewModel.screenState.value is LoginScreenState.Error)
        }

    @Test
    fun destinationCookies_validatesMusicDestinationAndForwardsScopedMapToUseCase() =
        runTest(testDispatcher) {
            val attemptId = viewModel.beginLoginAttempt()

            // www.youtube.com having SAPISID without music.youtube.com having login cookie must be rejected.
            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = null,
                destinationCookies =
                    mapOf(
                        "https://www.youtube.com" to "SAPISID=www-only",
                        "https://music.youtube.com" to "PREF=no-login",
                    ),
            )
            advanceUntilIdle()
            assertEquals(LoginScreenState.Empty, viewModel.screenState.value)

            val expectedDestinations =
                mapOf(
                    "https://music.youtube.com" to "SAPISID=music-val",
                    "https://www.youtube.com" to "SAPISID=www-val",
                )
            coEvery {
                completeYouTubeLogin(
                    cookie = "SAPISID=music-val",
                    visitorData = "placeholder-visitor",
                    dataSyncId = "placeholder-datasync",
                    destinationCookies = expectedDestinations,
                )
            } returns
                Result.success(
                    validSession(
                        cookie = "SAPISID=music-val",
                        visitorData = "placeholder-visitor",
                        dataSyncId = "placeholder-datasync",
                    ),
                )

            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = "SAPISID=music-val",
                visitorData = "placeholder-visitor",
                dataSyncId = "placeholder-datasync",
                destinationCookies = expectedDestinations,
            )
            advanceUntilIdle()

            assertTrue(viewModel.screenState.value is LoginScreenState.Success)
            coVerify(exactly = 1) {
                completeYouTubeLogin(
                    cookie = "SAPISID=music-val",
                    visitorData = "placeholder-visitor",
                    dataSyncId = "placeholder-datasync",
                    destinationCookies = expectedDestinations,
                )
            }
        }
}
