/*
 * Ozone Player (2026)
 * GMS Cast (Media3 CastPlayer) + Pure-Kotlin DLNA/UPnP repository.
 * Uses the shared zero-dependency LocalCastHttpServer via AndroidCastMediaPreparer (zero Ktor CIO).
 * Contains ZERO custom X509TrustManager implementations for Play Console safety.
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.cast

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.cast.protocol.AndroidCastMediaPreparer
import moe.rukamori.archivetune.cast.protocol.DlnaRemoteTransport
import moe.rukamori.archivetune.cast.protocol.DlnaRendererDevice
import moe.rukamori.archivetune.cast.protocol.RemoteCastForwardingPlayer
import moe.rukamori.archivetune.cast.protocol.UnifiedCastDiscovery
import moe.rukamori.archivetune.external.ExternalSourceRedactor
import moe.rukamori.archivetune.external.isSubsonicMediaIdOrUri
import timber.log.Timber
import java.util.Locale
import com.google.android.gms.cast.MediaMetadata as CastMetadata

class DefaultCastPlaybackRepository(
    context: Context,
) : CastPlaybackRepository {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val mediaPreparer = AndroidCastMediaPreparer(appContext)
    private val dlnaDiscovery = UnifiedCastDiscovery(appContext)

    private val mutableScreenState =
        MutableStateFlow<CastScreenState>(
            CastScreenState.Success(
                CastUiState(
                    isAvailable = true,
                    isConnected = false,
                    device = null,
                    volume = 1f,
                ),
            ),
        )
    override val screenState: StateFlow<CastScreenState> = mutableScreenState.asStateFlow()

    private val mutableRoutesState =
        MutableStateFlow<CastRoutePickerScreenState>(CastRoutePickerScreenState.Loading)
    override val routesState: StateFlow<CastRoutePickerScreenState> = mutableRoutesState.asStateFlow()

    private val gmsRoutesFlow = MutableStateFlow<List<CastRouteUiModel>>(emptyList())
    private val connectingDlnaRouteId = MutableStateFlow<String?>(null)
    private val activeDlnaRouteId = MutableStateFlow<String?>(null)

    private var castContext: CastContext? = null
    private var listenerRegistered = false
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var routeCallback: MediaRouter.Callback? = null

    @Volatile
    private var proxyPlayer: RemoteCastForwardingPlayer? = null

    @Volatile
    private var activeDlnaTransport: DlnaRemoteTransport? = null

    @Volatile
    private var onSessionStartingHook: (() -> Unit)? = null

    @Volatile
    private var onSessionEndedHook: (() -> Unit)? = null

    private var cachedDlnaDevices: List<DlnaRendererDevice> = emptyList()
    private var routesObserverJob: Job? = null
    private var dlnaStateJob: Job? = null
    private var dlnaConnectJob: Job? = null
    private var emptyTimeoutJob: Job? = null

    override val isCastingActive: Boolean
        get() = activeDlnaTransport != null ||
            connectingDlnaRouteId.value != null ||
            proxyPlayer?.isRemoteSessionActive == true ||
            castContext?.sessionManager?.currentCastSession?.let { it.isConnected || it.isConnecting } == true

    init {
        observeCombinedRoutes()
    }

    override fun createPlayer(
        context: Context,
        localPlayer: ExoPlayer,
        mediaItemResolver: CastMediaItemResolver,
    ): Player {
        val contextResult = castContext(context)
        val baseDelegate: Player = if (contextResult == null) {
            localPlayer
        } else {
            registerSessionListener(contextResult)
            val converter = GmsCastMediaItemConverter(
                mediaItemResolver = mediaItemResolver,
                mediaPreparer = mediaPreparer,
            )
            val remotePlayer = RemoteCastPlayer
                .Builder(appContext)
                .setMediaItemConverter(converter)
                .build()
            CastPlayer
                .Builder(appContext)
                .setLocalPlayer(localPlayer)
                .setRemotePlayer(remotePlayer)
                .build()
        }

        val forwarding = RemoteCastForwardingPlayer(
            delegate = baseDelegate,
            mediaPreparer = mediaPreparer,
            mediaItemResolver = mediaItemResolver,
        )
        proxyPlayer = forwarding
        return forwarding
    }

    override fun setCastLifecycleHooks(
        onSessionStarting: () -> Unit,
        onSessionEnded: () -> Unit,
    ) {
        onSessionStartingHook = onSessionStarting
        onSessionEndedHook = onSessionEnded
    }

    override fun startDiscovery() {
        if (!dlnaDiscovery.isLanConnected()) {
            emptyTimeoutJob?.cancel()
            mutableRoutesState.value = CastRoutePickerScreenState.Empty(CastEmptyReason.NO_NETWORK)
            return
        }

        dlnaDiscovery.startDiscovery()
        runOnMain {
            startGmsMediaRouterDiscovery()
        }
    }

    override fun stopDiscovery() {
        emptyTimeoutJob?.cancel()
        emptyTimeoutJob = null
        dlnaDiscovery.stopDiscovery()
        runOnMain {
            stopGmsMediaRouterDiscovery()
        }
    }

    override fun selectRoute(routeId: String): Boolean {
        val dlnaDevice = cachedDlnaDevices.firstOrNull { it.id == routeId }
        if (dlnaDevice != null) {
            return selectDlnaRoute(dlnaDevice)
        }

        var selectedGms = false
        val latch = java.util.concurrent.CountDownLatch(1)
        val selectBlock = {
            val router = mediaRouter ?: MediaRouter.getInstance(appContext).also { mediaRouter = it }
            val selector = routeSelector ?: castContext(appContext)?.mergedSelector?.also { routeSelector = it }
            val route = if (selector != null) {
                router.routes.firstOrNull { it.id == routeId && it.isSelectableCastRoute(router, selector) }
            } else {
                null
            }
            if (route != null && route != router.selectedRoute && !route.isSelected) {
                detachDlnaOnly(notifyEndHook = false)
                runCatching { onSessionStartingHook?.invoke() }
                router.selectRoute(route)
                refreshGmsRoutes()
                selectedGms = true
            }
            latch.countDown()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            selectBlock()
        } else {
            mainHandler.post(selectBlock)
            runCatching { latch.await(1_000, java.util.concurrent.TimeUnit.MILLISECONDS) }
        }
        return selectedGms
    }

    override fun disconnect() {
        val hadDlna = activeDlnaTransport != null || connectingDlnaRouteId.value != null
        val hadGms = castContext?.sessionManager?.currentCastSession != null

        detachDlnaOnly(notifyEndHook = false)

        if (hadGms) {
            runOnMain {
                castContext?.sessionManager?.endCurrentSession(true)
            }
        } else {
            mediaPreparer.stop()
            updateState(null)
        }

        if (hadDlna && !hadGms) {
            runCatching { onSessionEndedHook?.invoke() }
        }
    }

    override fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        val dlna = activeDlnaTransport
        if (dlna != null) {
            val current = (mutableScreenState.value as? CastScreenState.Success)?.uiState
            if (current != null) {
                mutableScreenState.value = CastScreenState.Success(current.copy(volume = clamped))
            }
            scope.launch {
                withContext(Dispatchers.IO) { dlna.setVolume(clamped) }
            }
            return
        }

        castContext?.sessionManager?.currentCastSession?.let { session ->
            runCatching { session.setVolume(clamped.toDouble()) }
                .onFailure { Timber.tag(TAG).w(it, "Unable to set Cast volume") }
        }
    }

    private fun selectDlnaRoute(device: DlnaRendererDevice): Boolean {
        if (device.id == activeDlnaRouteId.value || device.id == connectingDlnaRouteId.value) return false

        dlnaConnectJob?.cancel()
        connectingDlnaRouteId.value = device.id
        runCatching { onSessionStartingHook?.invoke() }

        // End any active GMS Cast session before switching output to DLNA.
        runOnMain {
            if (castContext?.sessionManager?.currentCastSession != null) {
                castContext?.sessionManager?.endCurrentSession(true)
            }
        }

        val transport = DlnaRemoteTransport(device)
        dlnaConnectJob = scope.launch {
            val prev = activeDlnaTransport
            if (prev != null) {
                proxyPlayer?.detachRemoteTransport(resumePositionLocally = false)
                prev.disconnect()
            }

            val ok = runCatching { transport.connect() }
                .onFailure { Timber.tag(TAG).w(it, "Unable to connect to DLNA renderer %s", device.name) }
                .getOrDefault(false)

            if (!ok) {
                connectingDlnaRouteId.value = null
                activeDlnaTransport = null
                activeDlnaRouteId.value = null
                updateState(castContext?.sessionManager?.currentCastSession)
                if (castContext?.sessionManager?.currentCastSession == null) {
                    runCatching { onSessionEndedHook?.invoke() }
                }
                return@launch
            }

            activeDlnaTransport = transport
            activeDlnaRouteId.value = device.id
            connectingDlnaRouteId.value = null

            observeDlnaTransport(transport)
            mutableScreenState.value = CastScreenState.Success(
                CastUiState(
                    isAvailable = true,
                    isConnected = true,
                    device = CastDeviceUiModel(
                        id = transport.deviceId,
                        name = transport.deviceName,
                        protocol = CastProtocol.DLNA,
                    ),
                    volume = transport.snapshot.value.volume,
                ),
            )
            proxyPlayer?.attachRemoteTransport(transport)
        }
        return true
    }

    private fun observeDlnaTransport(transport: DlnaRemoteTransport) {
        dlnaStateJob?.cancel()
        dlnaStateJob = scope.launch {
            transport.snapshot.collect { snap ->
                if (activeDlnaTransport !== transport) return@collect
                if (!snap.connected) {
                    detachDlnaOnly(notifyEndHook = true)
                    return@collect
                }
                mutableScreenState.value = CastScreenState.Success(
                    CastUiState(
                        isAvailable = true,
                        isConnected = true,
                        device = CastDeviceUiModel(
                            id = transport.deviceId,
                            name = transport.deviceName,
                            protocol = CastProtocol.DLNA,
                        ),
                        volume = snap.volume,
                    ),
                )
            }
        }
    }

    private fun detachDlnaOnly(notifyEndHook: Boolean) {
        dlnaConnectJob?.cancel()
        dlnaConnectJob = null
        dlnaStateJob?.cancel()
        dlnaStateJob = null
        val hadDlna = activeDlnaTransport != null || connectingDlnaRouteId.value != null
        connectingDlnaRouteId.value = null
        activeDlnaRouteId.value = null
        activeDlnaTransport = null
        proxyPlayer?.detachRemoteTransport(resumePositionLocally = true)
        if (hadDlna) {
            if (castContext?.sessionManager?.currentCastSession == null) {
                mediaPreparer.stop()
            }
            updateState(castContext?.sessionManager?.currentCastSession)
            if (notifyEndHook && castContext?.sessionManager?.currentCastSession == null) {
                runCatching { onSessionEndedHook?.invoke() }
            }
        }
    }

    private fun startGmsMediaRouterDiscovery() {
        if (routeCallback != null) {
            refreshGmsRoutes()
            return
        }
        val ctx = castContext(appContext) ?: run {
            gmsRoutesFlow.value = emptyList()
            return
        }
        val selector = runCatching { ctx.mergedSelector }
            .onFailure { Timber.tag(TAG).w(it, "Unable to resolve Cast mergedSelector") }
            .getOrNull() ?: return

        val router = mediaRouter ?: MediaRouter.getInstance(appContext).also { mediaRouter = it }
        routeSelector = selector

        val cb = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshGmsRoutes()
            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshGmsRoutes()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshGmsRoutes()
            override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refreshGmsRoutes()
            override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refreshGmsRoutes()
        }
        routeCallback = cb
        router.addCallback(
            selector,
            cb,
            MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
        )
        refreshGmsRoutes()
    }

    private fun stopGmsMediaRouterDiscovery() {
        val router = mediaRouter
        val cb = routeCallback
        routeCallback = null
        if (router != null && cb != null) {
            runCatching { router.removeCallback(cb) }
        }
    }

    private fun refreshGmsRoutes() {
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        gmsRoutesFlow.value = router.routes
            .asSequence()
            .filter { it.isSelectableCastRoute(router, selector) }
            .map { route ->
                CastRouteUiModel(
                    id = route.id,
                    name = route.name.toString(),
                    protocol = CastProtocol.CHROMECAST,
                    description = route.description?.toString()?.takeIf(String::isNotBlank),
                    selected = router.selectedRoute == route || route.isSelected,
                    enabled = route.isEnabled,
                    connecting = route.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING,
                )
            }
            .toList()
    }

    private fun MediaRouter.RouteInfo.isSelectableCastRoute(
        router: MediaRouter,
        selector: MediaRouteSelector,
    ): Boolean {
        val defaultRoute = router.defaultRoute
        return isEnabled &&
            this != defaultRoute &&
            id != defaultRoute.id &&
            !isDefault &&
            !isBluetooth &&
            !isSystemRoute &&
            matchesSelector(selector)
    }

    private fun observeCombinedRoutes() {
        routesObserverJob?.cancel()
        routesObserverJob = scope.launch {
            combine(
                gmsRoutesFlow,
                dlnaDiscovery.dlnaDevices,
                activeDlnaRouteId,
                connectingDlnaRouteId,
            ) { gmsRoutes, dlnaDevices, selectedDlnaId, connectingDlnaId ->
                cachedDlnaDevices = dlnaDevices
                val dlnaRoutes = dlnaDevices.map { dev ->
                    CastRouteUiModel(
                        id = dev.id,
                        name = dev.name,
                        protocol = CastProtocol.DLNA,
                        description = dev.modelName ?: dev.manufacturer ?: dev.host,
                        selected = dev.id == selectedDlnaId,
                        enabled = true,
                        connecting = dev.id == connectingDlnaId,
                    )
                }
                (gmsRoutes + dlnaRoutes)
                    .sortedWith(compareByDescending<CastRouteUiModel> { it.selected }.thenBy { it.name.lowercase() })
            }.collect { combined ->
                publishRoutes(combined)
            }
        }
    }

    private fun publishRoutes(routes: List<CastRouteUiModel>) {
        if (routes.isNotEmpty()) {
            emptyTimeoutJob?.cancel()
            emptyTimeoutJob = null
            mutableRoutesState.value = CastRoutePickerScreenState.Success(routes)
            return
        }
        if (!dlnaDiscovery.isLanConnected()) {
            emptyTimeoutJob?.cancel()
            emptyTimeoutJob = null
            mutableRoutesState.value = CastRoutePickerScreenState.Empty(CastEmptyReason.NO_NETWORK)
            return
        }
        if (mutableRoutesState.value !is CastRoutePickerScreenState.Empty) {
            mutableRoutesState.value = CastRoutePickerScreenState.Loading
            if (emptyTimeoutJob?.isActive != true) {
                emptyTimeoutJob = scope.launch {
                    delay(EMPTY_DISCOVERY_DELAY_MS)
                    if (gmsRoutesFlow.value.isEmpty() && cachedDlnaDevices.isEmpty()) {
                        val reason = if (dlnaDiscovery.isLanConnected()) {
                            CastEmptyReason.NO_DEVICES
                        } else {
                            CastEmptyReason.NO_NETWORK
                        }
                        mutableRoutesState.value = CastRoutePickerScreenState.Empty(reason)
                    }
                }
            }
        }
    }

    private fun castContext(context: Context): CastContext? =
        castContext ?: runCatching {
            CastContext.getSharedInstance(context.applicationContext)
        }.onFailure {
            Timber.tag(TAG).w(it, "Unable to initialize CastContext")
        }.getOrNull()
            ?.also { castContext = it }

    private fun registerSessionListener(context: CastContext) {
        if (listenerRegistered) return
        context.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
        listenerRegistered = true
        updateState(context.sessionManager.currentCastSession)
    }

    private val sessionListener =
        object : SessionManagerListener<CastSession> {
            override fun onSessionStarting(session: CastSession) {
                detachDlnaOnly(notifyEndHook = false)
                runCatching { onSessionStartingHook?.invoke() }
                updateState(session)
            }

            override fun onSessionStarted(session: CastSession, sessionId: String) {
                runCatching { onSessionStartingHook?.invoke() }
                updateState(session)
            }

            override fun onSessionStartFailed(session: CastSession, error: Int) {
                mediaPreparer.stop()
                updateState(null)
                if (activeDlnaTransport == null) {
                    runCatching { onSessionEndedHook?.invoke() }
                }
            }

            override fun onSessionEnding(session: CastSession) = updateState(session)

            override fun onSessionEnded(session: CastSession, error: Int) {
                mediaPreparer.stop()
                updateState(null)
                if (activeDlnaTransport == null) {
                    runCatching { onSessionEndedHook?.invoke() }
                }
            }

            override fun onSessionResuming(session: CastSession, sessionId: String) {
                detachDlnaOnly(notifyEndHook = false)
                runCatching { onSessionStartingHook?.invoke() }
                updateState(session)
            }

            override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
                runCatching { onSessionStartingHook?.invoke() }
                updateState(session)
            }

            override fun onSessionResumeFailed(session: CastSession, error: Int) {
                mediaPreparer.stop()
                updateState(null)
                if (activeDlnaTransport == null) {
                    runCatching { onSessionEndedHook?.invoke() }
                }
            }

            override fun onSessionSuspended(session: CastSession, reason: Int) = updateState(session)
        }

    private fun updateState(session: CastSession?) {
        if (activeDlnaTransport != null) return
        val device = session?.castDevice
        mutableScreenState.value =
            CastScreenState.Success(
                CastUiState(
                    isAvailable = true,
                    isConnected = session?.isConnected == true,
                    device = device?.friendlyName?.let { name ->
                        CastDeviceUiModel(
                            id = device.deviceId ?: name,
                            name = name,
                            protocol = CastProtocol.CHROMECAST,
                        )
                    },
                    volume = session?.volume?.toFloat()?.coerceIn(0f, 1f) ?: 1f,
                ),
            )
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    companion object {
        private const val TAG = "GmsCastRepo"
        private const val EMPTY_DISCOVERY_DELAY_MS = 3_500L
    }
}

private class GmsCastMediaItemConverter(
    private val mediaItemResolver: CastMediaItemResolver,
    private val mediaPreparer: AndroidCastMediaPreparer,
) : MediaItemConverter {
    private val delegate = DefaultMediaItemConverter()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val castMediaItem = mediaItem.resolveForReceiver()
        return delegate.toMediaQueueItem(castMediaItem)
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem =
        try {
            delegate.toMediaItem(mediaQueueItem)
        } catch (error: RuntimeException) {
            Timber.tag("Cast").w(error, "Falling back to manual Cast media item conversion")
            mediaQueueItem.toFallbackMediaItem()
        }

    private fun MediaItem.resolveForReceiver(): MediaItem {
        val uri = localConfiguration?.uri ?: return this
        val uriString = uri.toString()
        val isSubsonic = isSubsonicMediaIdOrUri(uriString) || isSubsonicMediaIdOrUri(mediaId)
        val hasSubsonicAuth = ExternalSourceRedactor.containsSubsonicAuthParams(uriString)
        val artHasSubsonicAuth = ExternalSourceRedactor.containsSubsonicAuthParams(mediaMetadata.artworkUri?.toString())
        if (uri.isHttpUrl() && !hasSubsonicAuth && !artHasSubsonicAuth && !SubsonicClientIsLanHttp(uriString)) {
            return this
        }
        mediaPreparer.prepare(this, mediaItemResolver)?.let { return it.mediaItem }
        // Never leak raw t=/s=/u= Subsonic credentials directly to external receivers if LocalCastHttpServer is unavailable.
        if (isSubsonic || hasSubsonicAuth) return this
        return mediaItemResolver.resolveForCast(this)
    }

    private fun SubsonicClientIsLanHttp(url: String): Boolean =
        moe.rukamori.archivetune.external.subsonic.SubsonicClient.isLanHttpUrl(url)

    private fun Uri.isHttpUrl(): Boolean {
        val normalizedScheme = scheme?.lowercase(Locale.US)
        return normalizedScheme == "http" || normalizedScheme == "https"
    }

    private fun MediaQueueItem.toFallbackMediaItem(): MediaItem {
        val mediaInfo = media
        val mediaId =
            mediaInfo?.contentId?.trim().takeUnless { it.isNullOrEmpty() }
                ?: mediaInfo?.contentUrl?.trim().takeUnless { it.isNullOrEmpty() }
                ?: itemId.toString()
        return MediaItem
            .Builder()
            .setMediaId(mediaId)
            .setUri(mediaInfo.resolveFallbackUri(mediaId))
            .setMimeType(mediaInfo?.contentType?.trim()?.takeIf { it.isNotEmpty() })
            .setTag(mediaInfo?.toAppMediaMetadata(mediaId))
            .setMediaMetadata(mediaInfo.toMedia3Metadata(mediaId))
            .build()
    }

    private fun MediaInfo?.resolveFallbackUri(mediaId: String): Uri {
        val contentId = this?.contentId?.trim()
        if (!contentId.isNullOrEmpty()) return contentId.toUri()
        val contentUrl = this?.contentUrl?.trim()
        if (!contentUrl.isNullOrEmpty()) return contentUrl.toUri()
        return mediaId.toUri()
    }

    private fun MediaInfo?.toMedia3Metadata(mediaId: String): androidx.media3.common.MediaMetadata {
        val castMetadata = this?.metadata
        val title = castMetadata?.stringValue(CastMetadata.KEY_TITLE) ?: mediaId
        val subtitle = castMetadata?.stringValue(CastMetadata.KEY_SUBTITLE)
        val artist = castMetadata?.stringValue(CastMetadata.KEY_ARTIST) ?: subtitle
        return androidx.media3.common.MediaMetadata
            .Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtist(artist)
            .setAlbumArtist(castMetadata?.stringValue(CastMetadata.KEY_ALBUM_ARTIST))
            .setAlbumTitle(castMetadata?.stringValue(CastMetadata.KEY_ALBUM_TITLE))
            .setComposer(castMetadata?.stringValue(CastMetadata.KEY_COMPOSER))
            .setArtworkUri(castMetadata?.images?.firstOrNull()?.url)
            .apply {
                if (castMetadata?.containsKey(CastMetadata.KEY_DISC_NUMBER) == true) {
                    setDiscNumber(castMetadata.getInt(CastMetadata.KEY_DISC_NUMBER))
                }
                if (castMetadata?.containsKey(CastMetadata.KEY_TRACK_NUMBER) == true) {
                    setTrackNumber(castMetadata.getInt(CastMetadata.KEY_TRACK_NUMBER))
                }
            }.setIsPlayable(true)
            .build()
    }

    private fun MediaInfo?.toAppMediaMetadata(mediaId: String): moe.rukamori.archivetune.models.MediaMetadata {
        val castMetadata = this?.metadata
        val title = castMetadata?.stringValue(CastMetadata.KEY_TITLE) ?: mediaId
        val artistText =
            castMetadata?.stringValue(CastMetadata.KEY_ARTIST)
                ?: castMetadata?.stringValue(CastMetadata.KEY_SUBTITLE)
        val albumTitle = castMetadata?.stringValue(CastMetadata.KEY_ALBUM_TITLE)
        return moe.rukamori.archivetune.models.MediaMetadata(
            id = mediaId,
            title = title,
            artists =
                artistText
                    ?.split(",")
                    ?.mapNotNull { it.trim().takeIf(String::isNotBlank) }
                    ?.map {
                        moe.rukamori.archivetune.models.MediaMetadata
                            .Artist(id = null, name = it)
                    }.orEmpty(),
            duration = -1,
            thumbnailUrl =
                castMetadata
                    ?.images
                    ?.firstOrNull()
                    ?.url
                    ?.toString(),
            album =
                albumTitle?.let {
                    moe.rukamori.archivetune.models.MediaMetadata.Album(
                        id = it,
                        title = it,
                    )
                },
        )
    }

    private fun CastMetadata.stringValue(key: String): String? =
        if (containsKey(key)) {
            getString(key)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
}
