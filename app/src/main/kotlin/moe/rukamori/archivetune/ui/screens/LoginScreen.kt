/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import timber.log.Timber
import moe.rukamori.archivetune.utils.AuthDomainValidator
import moe.rukamori.archivetune.utils.HttpRedactor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.ui.utils.backToMain
import moe.rukamori.archivetune.utils.keepScrollGestures
import moe.rukamori.archivetune.utils.resetAuthWebViewSession
import moe.rukamori.archivetune.viewmodels.LoginError
import moe.rukamori.archivetune.viewmodels.LoginEvent
import moe.rukamori.archivetune.viewmodels.LoginScreenState
import moe.rukamori.archivetune.viewmodels.LoginViewModel
import org.json.JSONObject

const val LOGIN_ROUTE = "login"
const val LOGIN_URL_ARGUMENT = "url"

fun buildLoginRoute(startUrl: String? = null): String {
    val resolvedUrl = startUrl?.trim().takeUnless { it.isNullOrBlank() } ?: return LOGIN_ROUTE
    return "$LOGIN_ROUTE?$LOGIN_URL_ARGUMENT=${Uri.encode(resolvedUrl)}"
}

private const val DEFAULT_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"

private val YOUTUBE_COOKIE_URLS =
    listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
    )

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    navController: NavController,
    startUrl: String? = null,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val loginSuccessMessage = stringResource(R.string.login_success)
    var webView: WebView? = null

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
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding(),
        ) {
            when (val currentState = screenState) {
                LoginScreenState.Loading -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.ytm_login_completing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                is LoginScreenState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text =
                                    stringResource(
                                        when (currentState.error) {
                                            LoginError.MissingDataSyncId -> R.string.ytm_login_missing_datasync_error
                                            LoginError.LoginFailed -> R.string.ytm_login_failed_error
                                        },
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel.retryLogin() }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }

                else -> Unit
            }

            AndroidView(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(0)
                        keepScrollGestures()
                        val cookieManager = CookieManager.getInstance()
                        webViewClient =
                            object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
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
                                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                    if (!AuthDomainValidator.isApprovedAuthUrl(url)) {
                                        Timber.w(
                                            "LoginScreen: blocked navigation to unapproved host: %s (unapproved domain)",
                                            HttpRedactor.sanitizeUrlForLogging(url),
                                        )
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    if (!AuthDomainValidator.isApprovedAuthUrl(url)) {
                                        Timber.w(
                                            "LoginScreen: unapproved origin detected onPageStarted: %s (stopping load)",
                                            HttpRedactor.sanitizeUrlForLogging(url),
                                        )
                                        view?.stopLoading()
                                    }
                                }

                                override fun onPageFinished(
                                    view: WebView,
                                    url: String?,
                                ) {
                                    if (!AuthDomainValidator.isApprovedYouTubeUrl(url)) {
                                        return
                                    }
                                    view.evaluateJavascript(
                                        """
                                        (function(){
                                            var out = {visitorData:'', dataSyncId:'', poToken:''};
                                            try {
                                                var c = window.ytcfg;
                                                if (c && c.get) {
                                                    out.visitorData = c.get('VISITOR_DATA') || '';
                                                    out.dataSyncId = c.get('DATASYNC_ID') || '';
                                                    out.poToken = c.get('PO_TOKEN') || '';
                                                }
                                                var y = window.yt && window.yt.config_;
                                                if (y) {
                                                    if (!out.visitorData && y.VISITOR_DATA) out.visitorData = y.VISITOR_DATA;
                                                    if (!out.dataSyncId && y.DATASYNC_ID) out.dataSyncId = y.DATASYNC_ID;
                                                }
                                                if (!out.visitorData || !out.dataSyncId || !out.poToken) {
                                                    var s = document.querySelectorAll('script');
                                                    for (var i = 0; i < s.length; i++) {
                                                        var txt = s[i].textContent || '';
                                                        if (!out.visitorData) {
                                                            var mv = txt.match(/"VISITOR_DATA":"([^"]+)"/);
                                                            if (mv) out.visitorData = mv[1];
                                                        }
                                                        if (!out.dataSyncId) {
                                                            var md = txt.match(/["'](?:DATASYNC_ID|dataSyncId)["']\s*:\s*["']([^"']+)["']/);
                                                            if (md) out.dataSyncId = md[1];
                                                        }
                                                        if (!out.poToken) {
                                                            var mp = txt.match(/"PO_TOKEN":"([^"]+)"/);
                                                            if (mp) out.poToken = mp[1];
                                                        }
                                                    }
                                                }
                                            } catch(e) {}
                                            return JSON.stringify(out);
                                        })()
                                        """.trimIndent(),
                                    ) { raw ->
                                        val parsedJson = AuthDomainValidator.parseJsResult(raw)
                                        if (parsedJson.isNotBlank()) {
                                            runCatching { JSONObject(parsedJson) }.getOrNull()?.let { obj ->
                                                viewModel.onVisitorDataExtracted(obj.optString("visitorData"))
                                                viewModel.onDataSyncIdExtracted(obj.optString("dataSyncId"))
                                                viewModel.onPoTokenExtracted(obj.optString("poToken"))
                                            }
                                        }
                                        mergeYouTubeCookies(cookieManager, url)
                                            ?.takeIf(::hasYouTubeLoginCookie)
                                            ?.let(viewModel::onCookiesCaptured)
                                    }
                                }

                                override fun doUpdateVisitedHistory(
                                    view: WebView?,
                                    url: String?,
                                    isReload: Boolean,
                                ) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    if (!AuthDomainValidator.isApprovedYouTubeUrl(url)) return
                                    mergeYouTubeCookies(cookieManager, url)
                                        ?.takeIf(::hasYouTubeLoginCookie)
                                        ?.let(viewModel::onCookiesCaptured)
                                }
                            }
                        val defaultUa = android.webkit.WebSettings.getDefaultUserAgent(context)
                        val cleanUa = defaultUa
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
                        val targetUrl = startUrl?.takeIf { AuthDomainValidator.isApprovedAuthUrl(it) } ?: DEFAULT_LOGIN_URL
                        resetAuthWebViewSession(
                            context = context,
                            webView = this,
                            clearCookies = startUrl.isNullOrBlank(),
                        ) {
                            loadUrl(targetUrl)
                        }
                        webView = this
                    }
                },
            )
        }
    }

    BackHandler(enabled = webView?.canGoBack() == true) {
        webView?.goBack()
    }
}

private fun mergeYouTubeCookies(
    cookieManager: CookieManager,
    currentUrl: String? = null,
): String? {
    val cookieParts = linkedMapOf<String, String>()
    val candidateUrls = linkedSetOf<String>()

    currentUrl.toYouTubeCookieOrigin()?.let(candidateUrls::add)
    candidateUrls.addAll(YOUTUBE_COOKIE_URLS)

    cookieManager.flush()

    candidateUrls.forEach { url ->
        cookieManager
            .getCookie(url)
            ?.split(";")
            ?.map(String::trim)
            ?.filter(String::isNotBlank)
            ?.forEach { part ->
                val separatorIndex = part.indexOf('=')
                if (separatorIndex <= 0) return@forEach

                val key = part.substring(0, separatorIndex).trim()
                val value = part.substring(separatorIndex + 1).trim()
                if (key.isNotEmpty()) {
                    cookieParts[key] = value
                }
            }
    }

    return cookieParts
        .takeIf { it.isNotEmpty() }
        ?.entries
        ?.joinToString(separator = "; ") { (key, value) -> "$key=$value" }
}

private fun String?.toYouTubeCookieOrigin(): String? {
    val parsed = this?.let(Uri::parse) ?: return null
    val host = parsed.host?.lowercase() ?: return null
    if (host != "youtube.com" && !host.endsWith(".youtube.com")) return null

    val scheme =
        parsed.scheme
            ?.takeIf { it.equals("https", ignoreCase = true) }
            ?: return null

    return "$scheme://$host"
}
