/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.AuthDomainValidator
import moe.rukamori.archivetune.utils.HttpRedactor
import moe.rukamori.archivetune.utils.WebAuthCleanupResult
import moe.rukamori.archivetune.utils.WebAuthScope
import moe.rukamori.archivetune.utils.YouTubeCookieMerger
import moe.rukamori.archivetune.utils.YouTubeDestinationCookieBundle
import moe.rukamori.archivetune.utils.keepScrollGestures
import moe.rukamori.archivetune.utils.resetAuthWebViewSession
import moe.rukamori.archivetune.viewmodels.LoginError
import moe.rukamori.archivetune.viewmodels.LoginEvent
import moe.rukamori.archivetune.viewmodels.LoginScreenState
import moe.rukamori.archivetune.viewmodels.LoginViewModel
import org.json.JSONObject
import timber.log.Timber
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

const val LOGIN_ROUTE = "login"
const val LOGIN_URL_ARGUMENT = "url"

fun buildLoginRoute(startUrl: String? = null): String {
    val resolvedUrl = startUrl?.trim().takeUnless { it.isNullOrBlank() } ?: return LOGIN_ROUTE
    return "$LOGIN_ROUTE?$LOGIN_URL_ARGUMENT=${Uri.encode(resolvedUrl)}"
}

private const val DEFAULT_LOGIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"

private const val EXTRACT_YOUTUBE_CONTEXT_JS =
    "(function(){try{var v='',d='',p='';var c=window.ytcfg;if(c&&c.get){v=c.get('VISITOR_DATA')||'';d=c.get('DATASYNC_ID')||'';p=c.get('PO_TOKEN')||'';}var y=window.yt&&window.yt.config_;if(y){if(!v&&y.VISITOR_DATA)v=y.VISITOR_DATA;if(!d&&y.DATASYNC_ID)d=y.DATASYNC_ID;}if(!v||!d||!p){var s=document.querySelectorAll('script');for(var i=0;i<s.length;i++){var t=s[i].textContent||'';if(!v){var mv=t.match(/\"VISITOR_DATA\":\"([^\"]+)\"/);if(mv)v=mv[1];}if(!d){var md=t.match(/[\\\"'](?:DATASYNC_ID|dataSyncId)[\\\"']\\s*:\\s*[\\\"']([^\\\"']+)[\\\"']/);if(md)d=md[1];}if(!p){var mp=t.match(/\"PO_TOKEN\":\"([^\"]+)\"/);if(mp)p=mp[1];}}}return JSON.stringify({visitorData:v||'',dataSyncId:d||'',poToken:p||''});}catch(e){return '{}';}})()"

/**
 * Manages the active WebView instance across Compose recomposition, release, and disposal.
 * Uses atomic + weak identity tracking so disposal always targets the latest actual instance,
 * never destroys the same instance twice, and does not retain destroyed WebViews or Activity contexts.
 */
internal class WebViewLifecycleController<T : Any>(
    private val onDestroyInstance: (T) -> Unit,
) {
    private val activeRef = AtomicReference<T?>(null)
    private val disposed = AtomicBoolean(false)
    private val destroyedRefs = mutableListOf<WeakReference<T>>()

    var currentInstance by mutableStateOf<T?>(null)
        private set

    val isDisposed: Boolean
        get() = disposed.get()

    fun attach(instance: T) {
        if (disposed.get()) {
            destroyOnce(instance)
            return
        }
        val previous = activeRef.getAndSet(instance)
        if (previous != null && previous !== instance) {
            destroyOnce(previous)
        }
        if (currentInstance !== instance) {
            currentInstance = instance
        }
    }

    fun isActive(instance: T?): Boolean =
        instance != null && !disposed.get() && activeRef.get() === instance

    fun release(instance: T) {
        if (activeRef.compareAndSet(instance, null)) {
            if (currentInstance === instance) {
                currentInstance = null
            }
        }
        destroyOnce(instance)
    }

    fun dispose() {
        disposed.set(true)
        val latest = activeRef.getAndSet(null)
        currentInstance = null
        if (latest != null) {
            destroyOnce(latest)
        }
    }

    private fun destroyOnce(instance: T) {
        synchronized(destroyedRefs) {
            destroyedRefs.removeAll { it.get() == null }
            if (destroyedRefs.any { it.get() === instance }) {
                return
            }
            destroyedRefs.add(WeakReference(instance))
        }
        onDestroyInstance(instance)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    navController: NavController,
    startUrl: String? = null,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val loginSuccessMessage = stringResource(R.string.login_success)
    val targetUrl =
        remember(startUrl) {
            startUrl?.takeIf { AuthDomainValidator.isApprovedAuthUrl(it) } ?: DEFAULT_LOGIN_URL
        }
    val webViewController = remember { WebViewLifecycleController(::destroyWebViewSafely) }
    val activeAttemptId = remember { AtomicLong(0L) }
    var canGoBack by remember { mutableStateOf(false) }

    val currentWebView = webViewController.currentInstance

    DisposableEffect(lifecycleOwner, currentWebView) {
        if (currentWebView == null) {
            return@DisposableEffect onDispose {}
        }
        val observer =
            LifecycleEventObserver { _, event ->
                if (!webViewController.isActive(currentWebView)) return@LifecycleEventObserver
                when (event) {
                    Lifecycle.Event.ON_RESUME -> currentWebView.onResume()
                    Lifecycle.Event.ON_PAUSE -> currentWebView.onPause()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(webViewController) {
        onDispose {
            webViewController.dispose()
        }
    }

    LaunchedEffect(viewModel, loginSuccessMessage) {
        viewModel.events.collect { event ->
            when (event) {
                LoginEvent.Completed -> {
                    Toast.makeText(context, loginSuccessMessage, Toast.LENGTH_SHORT).show()
                    navController.navigateUp()
                }
            }
        }
    }

    fun startFreshWebViewAttempt(targetWebView: WebView) {
        if (!webViewController.isActive(targetWebView)) return
        val attemptId = viewModel.beginLoginAttempt()
        activeAttemptId.set(attemptId)
        canGoBack = false
        resetAuthWebViewSession(
            context = context,
            webView = targetWebView,
            clearCookies = true,
            scope = WebAuthScope.YOUTUBE,
        ) { result ->
            if (!webViewController.isActive(targetWebView) || activeAttemptId.get() != attemptId) {
                return@resetAuthWebViewSession
            }
            when (result) {
                WebAuthCleanupResult.Complete -> targetWebView.loadUrl(targetUrl)
                is WebAuthCleanupResult.IncompleteResidualCookies -> viewModel.onSessionResetIncomplete(attemptId)
            }
        }
    }

    fun continueWithoutReset(targetWebView: WebView) {
        if (!webViewController.isActive(targetWebView)) return
        Timber.tag("WebAuthResetDiag").w(
            "LoginScreen: user selected Continue anyway after SessionResetIncomplete (targetOrigin=%s)",
            HttpRedactor.sanitizeUrlForLogging(targetUrl),
        )
        val attemptId = viewModel.beginLoginAttempt()
        activeAttemptId.set(attemptId)
        canGoBack = false
        targetWebView.loadUrl(targetUrl)
    }

    fun captureYouTubeSession(
        view: WebView,
        cookieManager: CookieManager,
        url: String?,
    ) {
        if (!webViewController.isActive(view)) return
        if (!AuthDomainValidator.isYouTubeLoginDestinationUrl(url)) return

        val attemptId = activeAttemptId.get()
        if (attemptId == 0L) return

        view.evaluateJavascript(EXTRACT_YOUTUBE_CONTEXT_JS) { rawResult ->
            if (!webViewController.isActive(view) || activeAttemptId.get() != attemptId) {
                return@evaluateJavascript
            }

            val parsedContext = parseExtractedYouTubeContext(rawResult)
            val destinationBundle = collectYouTubeCookies(cookieManager)
            viewModel.onYouTubeContextAndCookiesCaptured(
                attemptId = attemptId,
                cookie = destinationBundle.primaryMusicCookieHeader,
                visitorData = parsedContext.visitorData,
                dataSyncId = parsedContext.dataSyncId,
                poToken = parsedContext.poToken,
                destinationCookies = destinationBundle.cookiesByOrigin,
            )
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.login)) },
                navigationIcon = {
                    IconButton(
                        onClick = navController::navigateUp,
                        onLongClick = navController::backToMain,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding(),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { factoryContext ->
                    WebView(factoryContext).apply {
                        setBackgroundColor(0)
                        keepScrollGestures()
                        val cookieManager = CookieManager.getInstance()
                        val pageLoadInFlight = AtomicBoolean(false)

                        webViewClient =
                            object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val destinationUrl = request?.url?.toString()
                                    if (!AuthDomainValidator.isApprovedAuthUrl(destinationUrl)) {
                                        Timber.w(
                                            "LoginScreen: blocked navigation to unapproved host: %s (unapproved domain)",
                                            HttpRedactor.sanitizeUrlForLogging(destinationUrl),
                                        )
                                        return true
                                    }
                                    return false
                                }

                                @Deprecated("Deprecated in Java")
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    url: String?,
                                ): Boolean {
                                    if (!AuthDomainValidator.isApprovedAuthUrl(url)) {
                                        Timber.w(
                                            "LoginScreen: blocked navigation to unapproved host: %s (unapproved domain)",
                                            HttpRedactor.sanitizeUrlForLogging(url),
                                        )
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: Bitmap?,
                                ) {
                                    super.onPageStarted(view, url, favicon)
                                    canGoBack = view?.canGoBack() == true
                                    if (!AuthDomainValidator.isApprovedAuthUrl(url)) {
                                        pageLoadInFlight.set(false)
                                        Timber.w(
                                            "LoginScreen: unapproved origin detected onPageStarted: %s (stopping load)",
                                            HttpRedactor.sanitizeUrlForLogging(url),
                                        )
                                        view?.stopLoading()
                                        return
                                    }
                                    pageLoadInFlight.set(true)
                                }

                                override fun onPageFinished(
                                    view: WebView,
                                    url: String?,
                                ) {
                                    pageLoadInFlight.set(false)
                                    canGoBack = view.canGoBack()
                                    if (!AuthDomainValidator.isApprovedAuthUrl(url)) {
                                        return
                                    }
                                    captureYouTubeSession(view, cookieManager, url)
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean,
                                ) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    canGoBack = view?.canGoBack() == true
                                    if (view == null || !AuthDomainValidator.isApprovedAuthUrl(url)) {
                                        return
                                    }
                                    // Only capture during SPA history updates after the page load finished;
                                    // mid-load commits must wait for onPageFinished so ytcfg values are ready.
                                    if (!pageLoadInFlight.get()) {
                                        captureYouTubeSession(view, cookieManager, url)
                                    }
                                }
                            }

                        val defaultUa = WebSettings.getDefaultUserAgent(factoryContext)
                        val cleanUa =
                            defaultUa
                                .replace("; wv", "")
                                .replace(Regex("Version/\\d+\\.\\d+\\s?"), "")
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            userAgentString = cleanUa
                        }

                        webViewController.attach(this)
                        startFreshWebViewAttempt(this)
                    }
                },
                update = { view ->
                    webViewController.attach(view)
                },
                onRelease = { releasedWebView ->
                    webViewController.release(releasedWebView)
                },
            )

            if (screenState is LoginScreenState.Loading) {
                LinearProgressIndicator(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                )
            }

            val errorState = screenState as? LoginScreenState.Error
            if (errorState != null) {
                val messageRes =
                    when (errorState.error) {
                        LoginError.InvalidSession -> R.string.youtube_login_session_expired
                        LoginError.SessionResetIncomplete -> R.string.web_session_reset_incomplete
                        LoginError.MissingDataSyncId ->
                            if (errorState.canRetryWithCurrentSession) {
                                R.string.youtube_login_missing_context
                            } else {
                                R.string.youtube_login_session_expired
                            }
                        LoginError.TransientFailure ->
                            if (errorState.canRetryWithCurrentSession) {
                                R.string.youtube_login_transient_error
                            } else {
                                R.string.youtube_login_session_expired
                            }
                    }

                Surface(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    tonalElevation = 6.dp,
                ) {
                    if (errorState.error == LoginError.SessionResetIncomplete) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(messageRes),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        webViewController.currentInstance?.let(::startFreshWebViewAttempt)
                                    },
                                ) {
                                    Text(stringResource(R.string.retry))
                                }
                                TextButton(
                                    onClick = {
                                        webViewController.currentInstance?.let(::continueWithoutReset)
                                    },
                                ) {
                                    Text(stringResource(R.string.continue_anyway))
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(messageRes),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (errorState.canRetryWithCurrentSession) {
                                TextButton(
                                    onClick = {
                                        if (!viewModel.retryLogin()) {
                                            webViewController.currentInstance?.let(::startFreshWebViewAttempt)
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.retry))
                                }
                            }
                            if (errorState.requiresReauthentication) {
                                TextButton(
                                    onClick = {
                                        webViewController.currentInstance?.let(::startFreshWebViewAttempt)
                                    },
                                ) {
                                    Text(stringResource(R.string.sign_in_again))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewController.currentInstance?.goBack()
    }
}

private data class ExtractedYouTubeContext(
    val visitorData: String? = null,
    val dataSyncId: String? = null,
    val poToken: String? = null,
)

private fun parseExtractedYouTubeContext(rawResult: String?): ExtractedYouTubeContext {
    val unwrapped = AuthDomainValidator.parseJsResult(rawResult)
    if (unwrapped.isBlank()) return ExtractedYouTubeContext()
    return runCatching {
        val json = JSONObject(unwrapped)
        ExtractedYouTubeContext(
            visitorData = json.optString("visitorData").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
            dataSyncId = json.optString("dataSyncId").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
            poToken = json.optString("poToken").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) },
        )
    }.getOrElse { ExtractedYouTubeContext() }
}

private fun collectYouTubeCookies(
    cookieManager: CookieManager,
): YouTubeDestinationCookieBundle {
    cookieManager.flush()
    return YouTubeCookieMerger.collectForDestinations(
        cookieProvider = { origin -> cookieManager.getCookie(origin) },
    )
}

private fun destroyWebViewSafely(webView: WebView) {
    webView.stopLoading()
    webView.onPause()
    webView.setOnTouchListener(null)
    webView.webChromeClient = null
    webView.webViewClient = WebViewClient()
    (webView.parent as? ViewGroup)?.removeView(webView)
    webView.removeAllViews()
    webView.destroy()
}
