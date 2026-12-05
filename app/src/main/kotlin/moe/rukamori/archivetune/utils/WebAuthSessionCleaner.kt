/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.utils

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Defines which authentication service's WebView origins and cookies should be cleared.
 * Scoping prevents resetting YouTube login state from wiping Spotify sessions (and vice versa)
 * or touching unrelated WebView origins.
 */
enum class WebAuthScope {
    YOUTUBE,
    SPOTIFY,
}

/**
 * Explicit outcome of a scoped WebView auth cleanup operation.
 * Android's [CookieManager] lacks domain-scoped deletion and does not expose cookie Path, Domain,
 * or Partitioned attributes; when targeted expiration leaves residual cookies on scoped URLs,
 * callers receive [IncompleteResidualCookies] rather than silently treating the reset as complete
 * or invoking global [CookieManager.removeAllCookies].
 */
sealed interface WebAuthCleanupResult {
    data object Complete : WebAuthCleanupResult

    data class IncompleteResidualCookies(
        val scope: WebAuthScope,
        val remainingOriginCount: Int,
    ) : WebAuthCleanupResult
}

internal interface WebStorageAdapter {
    fun getOrigins(callback: (Set<String>) -> Unit)

    fun deleteOrigin(origin: String)
}

internal interface CookieStoreAdapter {
    fun getCookie(url: String): String?

    fun setCookie(
        url: String,
        value: String,
        callback: () -> Unit,
    )

    fun flush()
}

internal object WebAuthScopeConfig {
    private val YOUTUBE_ORIGIN_SUFFIXES =
        listOf(
            "youtube.com",
            "google.com",
            "recaptcha.net",
            "gstatic.com",
            "googleusercontent.com",
            "youtu.be",
        )

    private val SPOTIFY_ORIGIN_SUFFIXES =
        listOf(
            "spotify.com",
            "scdn.co",
            "spotifycdn.com",
        )

    private val YOUTUBE_COOKIE_TARGET_URLS =
        listOf(
            "https://music.youtube.com",
            "https://www.youtube.com",
            "https://m.youtube.com",
            "https://youtube.com",
            "https://accounts.youtube.com",
            "https://consent.youtube.com",
            "https://accounts.google.com",
            "https://accounts.google.com/accounts",
            "https://accounts.google.com/ServiceLogin",
            "https://accounts.google.com/v3/signin",
            "https://accounts.google.com/signin",
            "https://myaccount.google.com",
            "https://consent.google.com",
            "https://www.google.com",
            "https://google.com",
            "https://recaptcha.net",
            "https://www.recaptcha.net",
        )

    private val YOUTUBE_VERIFICATION_URLS = YOUTUBE_COOKIE_TARGET_URLS

    private val SPOTIFY_COOKIE_TARGET_URLS =
        listOf(
            "https://open.spotify.com",
            "https://accounts.spotify.com",
            "https://www.spotify.com",
            "https://spotify.com",
        )

    private val SPOTIFY_VERIFICATION_URLS = SPOTIFY_COOKIE_TARGET_URLS

    fun originSuffixes(scope: WebAuthScope): List<String> =
        when (scope) {
            WebAuthScope.YOUTUBE -> YOUTUBE_ORIGIN_SUFFIXES
            WebAuthScope.SPOTIFY -> SPOTIFY_ORIGIN_SUFFIXES
        }

    fun cookieTargetUrls(scope: WebAuthScope): List<String> =
        when (scope) {
            WebAuthScope.YOUTUBE -> YOUTUBE_COOKIE_TARGET_URLS
            WebAuthScope.SPOTIFY -> SPOTIFY_COOKIE_TARGET_URLS
        }

    fun verificationUrls(scope: WebAuthScope): List<String> =
        when (scope) {
            WebAuthScope.YOUTUBE -> YOUTUBE_VERIFICATION_URLS
            WebAuthScope.SPOTIFY -> SPOTIFY_VERIFICATION_URLS
        }

    fun filterMatchingOrigins(
        origins: Iterable<String>,
        scope: WebAuthScope,
    ): List<String> {
        val suffixes = originSuffixes(scope)
        return origins.filter { origin ->
            val host = extractHost(origin) ?: return@filter false
            suffixes.any { suffix -> host == suffix || host.endsWith(".$suffix") }
        }
    }

    fun buildExpirationInstructions(
        targetUrl: String,
        rawCookieHeader: String?,
        scope: WebAuthScope,
    ): List<Pair<String, String>> {
        if (rawCookieHeader.isNullOrBlank()) return emptyList()
        val uri = runCatching { URI.create(targetUrl) }.getOrNull() ?: return emptyList()
        val host = uri.host?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) ?: return emptyList()
        val path = uri.path?.takeIf { it.isNotBlank() && it != "/" }
        val baseDomain = originSuffixes(scope).firstOrNull { suffix -> host == suffix || host.endsWith(".$suffix") }

        val cookieNames = extractCookieNames(rawCookieHeader)

        if (cookieNames.isEmpty()) return emptyList()

        val hostRootUrl = "https://$host/"
        val instructions = linkedSetOf<Pair<String, String>>()

        for (name in cookieNames) {
            // RFC 6265bis: __Host- cookies must not specify Domain and must include Path=/ and Secure.
            if (name.startsWith("__Host-", ignoreCase = true)) {
                instructions.add(
                    hostRootUrl to "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Secure",
                )
                continue
            }

            val secureAttr = if (name.startsWith("__Secure-", ignoreCase = true)) "; Secure" else ""

            // Expire host-only cookie at root path and any scoped target path.
            instructions.add(
                hostRootUrl to "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/$secureAttr",
            )
            if (path != null) {
                instructions.add(
                    targetUrl to "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=$path$secureAttr",
                )
            }

            // Expire domain-scoped cookies on the subdomain (if any) and registrable base domain.
            if (baseDomain != null) {
                instructions.add(
                    "https://$baseDomain/" to
                        "$name=; Domain=.$baseDomain; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT$secureAttr",
                )
                if (host != baseDomain) {
                    instructions.add(
                        hostRootUrl to
                            "$name=; Domain=.$host; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT$secureAttr",
                    )
                }
            }
        }

        return instructions.toList()
    }

    fun extractCookieNames(rawCookieHeader: String?): List<String> {
        if (rawCookieHeader.isNullOrBlank()) return emptyList()
        return rawCookieHeader
            .split(';')
            .asSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim().takeIf(String::isNotEmpty)
            }.distinct()
            .toList()
    }

    fun extractHost(origin: String): String? {
        val uri = runCatching { URI.create(origin.trim()) }.getOrNull() ?: return null
        return uri.host?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank)
    }
}

internal object WebAuthCleanupEngine {
    fun clearScopedSession(
        storage: WebStorageAdapter,
        cookieStore: CookieStoreAdapter,
        scope: WebAuthScope,
        clearCookies: Boolean,
        onComplete: (WebAuthCleanupResult) -> Unit,
    ) {
        clearScopedWebStorage(storage, scope) {
            if (!clearCookies) {
                onComplete(WebAuthCleanupResult.Complete)
                return@clearScopedWebStorage
            }
            clearScopedCookies(cookieStore, scope, onComplete)
        }
    }

    fun clearScopedWebStorage(
        storage: WebStorageAdapter,
        scope: WebAuthScope,
        onComplete: () -> Unit,
    ) {
        storage.getOrigins { origins ->
            val matching = WebAuthScopeConfig.filterMatchingOrigins(origins, scope)
            matching.forEach(storage::deleteOrigin)
            onComplete()
        }
    }

    fun clearScopedCookies(
        cookieStore: CookieStoreAdapter,
        scope: WebAuthScope,
        onComplete: (WebAuthCleanupResult) -> Unit,
    ) {
        val allInstructions = linkedSetOf<Pair<String, String>>()
        for (targetUrl in WebAuthScopeConfig.cookieTargetUrls(scope)) {
            val rawCookies = cookieStore.getCookie(targetUrl)
            allInstructions.addAll(
                WebAuthScopeConfig.buildExpirationInstructions(
                    targetUrl = targetUrl,
                    rawCookieHeader = rawCookies,
                    scope = scope,
                ),
            )
        }

        if (allInstructions.isEmpty()) {
            cookieStore.flush()
            onComplete(WebAuthCleanupResult.Complete)
            return
        }

        val pending = AtomicInteger(allInstructions.size)
        val instructionList = allInstructions.toList()

        fun finishTargetedPass() {
            cookieStore.flush()
            val residualEntries =
                WebAuthScopeConfig.verificationUrls(scope).mapNotNull { url ->
                    val rawCookie = cookieStore.getCookie(url)
                    if (rawCookie.isNullOrBlank()) {
                        null
                    } else {
                        val host = WebAuthScopeConfig.extractHost(url) ?: "unknown"
                        val cookieNames = WebAuthScopeConfig.extractCookieNames(rawCookie)
                        host to cookieNames
                    }
                }
            if (residualEntries.isEmpty()) {
                onComplete(WebAuthCleanupResult.Complete)
                return
            }

            // Android's CookieManager API does not support domain-scoped deletion and does not
            // expose cookie Domain, Path, or Partitioned attributes. Never fall back to global
            // removeAllCookies()/removeSessionCookies(), which would wipe unrelated WebView origins
            // (e.g. Spotify vs YouTube); surface the incomplete outcome explicitly instead.
            Timber.w(
                "WebAuthSessionCleaner: %s scoped cookie cleanup incomplete (%d verification URLs still contain cookies)",
                scope.name,
                residualEntries.size,
            )
            for ((host, cookieNames) in residualEntries) {
                Timber.tag("WebAuthResetDiag").w(
                    "scope=%s host=%s cookieNames=[%s]",
                    scope.name,
                    host,
                    cookieNames.joinToString(","),
                )
            }
            onComplete(
                WebAuthCleanupResult.IncompleteResidualCookies(
                    scope = scope,
                    remainingOriginCount = residualEntries.size,
                ),
            )
        }

        for ((url, header) in instructionList) {
            cookieStore.setCookie(url, header) {
                if (pending.decrementAndGet() == 0) {
                    finishTargetedPass()
                }
            }
        }
    }
}

private class AndroidWebStorageAdapter(
    private val webStorage: WebStorage = WebStorage.getInstance(),
) : WebStorageAdapter {
    override fun getOrigins(callback: (Set<String>) -> Unit) {
        webStorage.getOrigins { origins ->
            val keys =
                origins
                    ?.keys
                    ?.mapNotNull { it as? String }
                    ?.toSet()
                    .orEmpty()
            callback(keys)
        }
    }

    override fun deleteOrigin(origin: String) {
        webStorage.deleteOrigin(origin)
    }
}

private class AndroidCookieStoreAdapter(
    private val cookieManager: CookieManager = CookieManager.getInstance(),
) : CookieStoreAdapter {
    override fun getCookie(url: String): String? = cookieManager.getCookie(url)

    override fun setCookie(
        url: String,
        value: String,
        callback: () -> Unit,
    ) {
        cookieManager.setCookie(url, value) {
            callback()
        }
    }

    override fun flush() {
        cookieManager.flush()
    }
}

private fun runOnMainThread(action: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
        action()
    } else {
        Handler(Looper.getMainLooper()).post(action)
    }
}

fun clearPlaybackWebAuthSession(
    context: Context,
    onResult: (WebAuthCleanupResult) -> Unit,
) {
    // context kept in signature for caller compatibility; Android WebStorage/CookieManager are process-scoped.
    @Suppress("UNUSED_VARIABLE")
    val appContext = context.applicationContext
    runOnMainThread {
        WebAuthCleanupEngine.clearScopedSession(
            storage = AndroidWebStorageAdapter(),
            cookieStore = AndroidCookieStoreAdapter(),
            scope = WebAuthScope.YOUTUBE,
            clearCookies = true,
            onComplete = onResult,
        )
    }
}

suspend fun clearWebAuthSession(
    context: Context,
    scope: WebAuthScope = WebAuthScope.YOUTUBE,
): WebAuthCleanupResult {
    @Suppress("UNUSED_VARIABLE")
    val appContext = context.applicationContext
    return withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            WebAuthCleanupEngine.clearScopedSession(
                storage = AndroidWebStorageAdapter(),
                cookieStore = AndroidCookieStoreAdapter(),
                scope = scope,
                clearCookies = true,
            ) { result ->
                if (continuation.isActive) {
                    continuation.resume(result)
                }
            }
        }
    }
}

// Compose parents (bottom sheet, pager) otherwise steal vertical drags from the page.
@SuppressLint("ClickableViewAccessibility")
fun WebView.keepScrollGestures() {
    setOnTouchListener { view, _ ->
        view.parent?.requestDisallowInterceptTouchEvent(true)
        false
    }
}

fun resetAuthWebViewSession(
    context: Context,
    webView: WebView,
    clearCookies: Boolean = true,
    scope: WebAuthScope = WebAuthScope.YOUTUBE,
    onResult: (WebAuthCleanupResult) -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val appContext = context.applicationContext
    runOnMainThread {
        webView.stopLoading()
        webView.clearHistory()
        webView.clearFormData()
        // Avoid clearCache(true) and WebViewDatabase.clear*(): those are global across all WebView
        // origins in the app and would wipe unrelated saved HTTP auth credentials or disk state.
        webView.clearCache(false)

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        WebAuthCleanupEngine.clearScopedSession(
            storage = AndroidWebStorageAdapter(),
            cookieStore = AndroidCookieStoreAdapter(cookieManager),
            scope = scope,
            clearCookies = clearCookies,
        ) { result ->
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
            onResult(result)
        }
    }
}
