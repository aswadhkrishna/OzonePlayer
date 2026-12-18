/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie
import moe.rukamori.archivetune.ui.component.IconButton
import moe.rukamori.archivetune.utils.AuthDomainValidator
import moe.rukamori.archivetune.utils.HttpRedactor
import moe.rukamori.archivetune.utils.keepScrollGestures
import moe.rukamori.archivetune.viewmodels.LoginError
import moe.rukamori.archivetune.viewmodels.LoginScreenState
import org.json.JSONObject
import timber.log.Timber

const val LOGIN_ROUTE = "login"
const val LOGIN_URL_ARGUMENT = "url"

fun buildLoginRoute(startUrl: String? = null): String {
    val resolvedUrl = startUrl?.trim().takeUnless { it.isNullOrBlank() } ?: return LOGIN_ROUTE
    return "$LOGIN_ROUTE?$LOGIN_URL_ARGUMENT=${Uri.encode(resolvedUrl)}"
}

private const val DEFAULT_LOGIN_URL = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"

private val YOUTUBE_COOKIE_URLS =
    listOf(
        "https://music.youtube.com",
        "https://www.youtube.com",
        "https://youtube.com",
    )

private val EXTRACTION_SCRIPT =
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
    """.trimIndent()

private class LoginWebViewHolder {
    var view: WebView? = null
}

@Composable
fun LoginScreen(
    navController: NavController,
    startUrl: String? = null,
) {
    val context = LocalContext.current
    var hasLaunched by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(startUrl) {
        if (!hasLaunched) {
            hasLaunched = true
            LoginActivity.launch(context, startUrl)
            navController.navigateUp()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoginWebViewContent(
    startUrl: String?,
    screenState: LoginScreenState,
    onVisitorDataExtracted: (String?) -> Unit,
    onDataSyncIdExtracted: (String?) -> Unit,
    onPoTokenExtracted: (String?) -> Unit,
    onCookiesCaptured: (String?) -> Unit,
    onRetryLogin: () -> Unit,
    onClose: () -> Unit,
) {
    val targetUrl = remember(startUrl) {
        startUrl?.takeIf { AuthDomainValidator.isApprovedAuthUrl(it) } ?: DEFAULT_LOGIN_URL
    }
    val webViewHolder = remember { LoginWebViewHolder() }
    var canGoBack by remember { mutableStateOf(false) }
    var pageLoadProgress by remember { mutableIntStateOf(0) }
    var webViewError by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.login)) },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        onLongClick = onClose,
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
            if (!webViewError) {
                key(webViewGeneration) {
                    AndroidView<View>(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            try {
                                WebView(ctx).apply {
                                    layoutParams =
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                    keepScrollGestures()
                                    val cookieManager = CookieManager.getInstance()
                                    cookieManager.setAcceptCookie(true)
                                    cookieManager.setAcceptThirdPartyCookies(this, true)
                                    webChromeClient =
                                        object : WebChromeClient() {
                                            override fun onProgressChanged(
                                                view: WebView?,
                                                newProgress: Int,
                                            ) {
                                                pageLoadProgress = newProgress.coerceIn(0, 100)
                                            }
                                        }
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
                                                if (url == "about:blank") return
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
                                                canGoBack = view.canGoBack()
                                                if (!isMusicYouTubePage(url)) {
                                                    return
                                                }
                                                view.evaluateJavascript(EXTRACTION_SCRIPT) { raw ->
                                                    val parsedJson = AuthDomainValidator.parseJsResult(raw)
                                                    if (parsedJson.isNotBlank()) {
                                                        runCatching { JSONObject(parsedJson) }.getOrNull()?.let { obj ->
                                                            onVisitorDataExtracted(obj.optString("visitorData"))
                                                            onDataSyncIdExtracted(obj.optString("dataSyncId"))
                                                            onPoTokenExtracted(obj.optString("poToken"))
                                                        }
                                                    }
                                                    mergeYouTubeCookies(cookieManager, url)
                                                        ?.takeIf(::hasYouTubeLoginCookie)
                                                        ?.let { cookie ->
                                                            cookieManager.flush()
                                                            onCookiesCaptured(cookie)
                                                        }
                                                }
                                            }

                                            override fun doUpdateVisitedHistory(
                                                view: WebView?,
                                                url: String?,
                                                isReload: Boolean,
                                            ) {
                                                super.doUpdateVisitedHistory(view, url, isReload)
                                                canGoBack = view?.canGoBack() == true
                                                if (!isMusicYouTubePage(url)) return
                                                mergeYouTubeCookies(cookieManager, url)
                                                    ?.takeIf(::hasYouTubeLoginCookie)
                                                    ?.let { cookie ->
                                                        cookieManager.flush()
                                                        onCookiesCaptured(cookie)
                                                    }
                                            }

                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: RenderProcessGoneDetail?,
                                            ): Boolean {
                                                Timber.w("LoginScreen: WebView render process gone (didCrash=%s)", detail?.didCrash())
                                                webViewError = true
                                                return true
                                            }
                                        }
                                    val defaultUa =
                                        settings.userAgentString.ifBlank {
                                            android.webkit.WebSettings.getDefaultUserAgent(ctx)
                                        }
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
                                    webViewHolder.view = this
                                    post {
                                        if (webViewHolder.view === this) {
                                            loadUrl(targetUrl)
                                        }
                                    }
                                }
                            } catch (t: Throwable) {
                                Timber.e(t, "LoginScreen: Failed to initialize WebView")
                                webViewError = true
                                View(ctx)
                            }
                        },
                        onRelease = { view ->
                            if (view is WebView) {
                                if (webViewHolder.view === view) {
                                    webViewHolder.view = null
                                }
                                view.stopLoading()
                                view.loadUrl("about:blank")
                                (view.parent as? ViewGroup)?.removeView(view)
                                view.destroy()
                            }
                        },
                    )
                }
            }

            Column(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
            ) {
                if (pageLoadProgress in 1..99 || screenState is LoginScreenState.Loading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                when {
                    webViewError -> {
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
                                    text = stringResource(R.string.ytm_login_webview_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        webViewError = false
                                        pageLoadProgress = 0
                                        webViewGeneration++
                                    },
                                ) {
                                    Text(stringResource(R.string.retry))
                                }
                            }
                        }
                    }

                    screenState is LoginScreenState.Loading -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.ytm_login_completing),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }

                    screenState is LoginScreenState.Error -> {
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
                                            when (screenState.error) {
                                                LoginError.MissingDataSyncId -> R.string.ytm_login_missing_datasync_error
                                                LoginError.LoginFailed -> R.string.ytm_login_failed_error
                                            },
                                        ),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onRetryLogin) {
                                    Text(stringResource(R.string.retry))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    BackHandler(enabled = canGoBack) {
        webViewHolder.view?.goBack()
    }
}

private fun isMusicYouTubePage(url: String?): Boolean {
    if (!AuthDomainValidator.isApprovedYouTubeUrl(url)) return false
    val host = url?.let(Uri::parse)?.host?.lowercase() ?: return false
    return host == "music.youtube.com"
}

private fun mergeYouTubeCookies(
    cookieManager: CookieManager,
    currentUrl: String? = null,
): String? {
    val cookieParts = linkedMapOf<String, String>()
    val candidateUrls = linkedSetOf<String>()

    currentUrl.toYouTubeCookieOrigin()?.let(candidateUrls::add)
    candidateUrls.addAll(YOUTUBE_COOKIE_URLS)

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
