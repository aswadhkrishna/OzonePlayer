/*
 * Ozone Player (2026)
 * Pure-Kotlin FOSS Cast & DLNA/UPnP repository (zero GMS / zero protobuf / zero Ktor CIO).
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(UnstableApi::class)

package moe.rukamori.archivetune.cast

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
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
import moe.rukamori.archivetune.cast.protocol.ChromecastDevice
import moe.rukamori.archivetune.cast.protocol.DlnaRemoteTransport
import moe.rukamori.archivetune.cast.protocol.DlnaRendererDevice
import moe.rukamori.archivetune.cast.protocol.FossChromecastDiscovery
import moe.rukamori.archivetune.cast.protocol.PureChromecastTransport
import moe.rukamori.archivetune.cast.protocol.RemoteCastForwardingPlayer
import moe.rukamori.archivetune.cast.protocol.RemoteMediaTransport
import moe.rukamori.archivetune.cast.protocol.UnifiedCastDiscovery
import timber.log.Timber

class DefaultCastPlaybackRepository(
    context: Context,
) : CastPlaybackRepository {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val mediaPreparer = AndroidCastMediaPreparer(appContext)
    private val dlnaDiscovery = UnifiedCastDiscovery(appContext)
    private val chromecastDiscovery = FossChromecastDiscovery(appContext)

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

    private val connectingRouteId = MutableStateFlow<String?>(null)
    private val activeRouteId = MutableStateFlow<String?>(null)

    @Volatile
    private var proxyPlayer: RemoteCastForwardingPlayer? = null

    @Volatile
    private var activeTransport: RemoteMediaTransport? = null

    @Volatile
    private var onSessionStartingHook: (() -> Unit)? = null

    @Volatile
    private var onSessionEndedHook: (() -> Unit)? = null

    private var discoveryObserverJob: Job? = null
    private var emptyTimeoutJob: Job? = null
    private var transportStateJob: Job? = null
    private var connectJob: Job? = null

    private var cachedChromecasts: List<ChromecastDevice> = emptyList()
    private var cachedDlnaDevices: List<DlnaRendererDevice> = emptyList()

    override val isCastingActive: Boolean
        get() = activeTransport != null || connectingRouteId.value != null

    init {
        observeDiscoveredRoutes()
    }

    override fun createPlayer(
        context: Context,
        localPlayer: ExoPlayer,
        mediaItemResolver: CastMediaItemResolver,
    ): Player {
        val player = RemoteCastForwardingPlayer(
            delegate = localPlayer,
            mediaPreparer = mediaPreparer,
            mediaItemResolver = mediaItemResolver,
        )
        proxyPlayer = player
        return player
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
        chromecastDiscovery.start()
        refreshCombinedRoutes()
    }

    override fun stopDiscovery() {
        emptyTimeoutJob?.cancel()
        emptyTimeoutJob = null
        dlnaDiscovery.stopDiscovery()
        chromecastDiscovery.stop()
    }

    override fun selectRoute(routeId: String): Boolean {
        if (routeId == activeRouteId.value || routeId == connectingRouteId.value) return false

        val chromecast = cachedChromecasts.firstOrNull { it.id == routeId }
        val dlna = cachedDlnaDevices.firstOrNull { it.id == routeId }
        if (chromecast == null && dlna == null) return false

        connectJob?.cancel()
        connectingRouteId.value = routeId

        // Enforce Dual Play & Bit-Perfect mutual exclusion immediately before opening remote transport.
        runCatching { onSessionStartingHook?.invoke() }

        val transport: RemoteMediaTransport = when {
            chromecast != null -> PureChromecastTransport(chromecast)
            else -> DlnaRemoteTransport(dlna!!)
        }

        connectJob = scope.launch {
            val prevTransport = activeTransport
            if (prevTransport != null) {
                proxyPlayer?.detachRemoteTransport(resumePositionLocally = false)
                prevTransport.disconnect()
            }

            val connected = runCatching { transport.connect() }
                .onFailure { Timber.tag(TAG).w(it, "Cast connect failed for %s", routeId) }
                .getOrDefault(false)

            if (!connected) {
                connectingRouteId.value = null
                activeTransport = null
                activeRouteId.value = null
                updateConnectedUi(device = null, volume = 1f)
                runCatching { onSessionEndedHook?.invoke() }
                return@launch
            }

            activeTransport = transport
            activeRouteId.value = routeId
            connectingRouteId.value = null

            observeActiveTransport(transport)
            updateConnectedUi(
                device = CastDeviceUiModel(
                    id = transport.deviceId,
                    name = transport.deviceName,
                    protocol = transport.protocol,
                ),
                volume = transport.snapshot.value.volume,
            )

            proxyPlayer?.attachRemoteTransport(transport)
        }
        return true
    }

    override fun disconnect() {
        connectJob?.cancel()
        connectJob = null
        transportStateJob?.cancel()
        transportStateJob = null

        val hadSession = activeTransport != null || connectingRouteId.value != null
        connectingRouteId.value = null
        activeRouteId.value = null
        activeTransport = null

        proxyPlayer?.detachRemoteTransport(resumePositionLocally = true)
        mediaPreparer.stop()
        updateConnectedUi(device = null, volume = 1f)

        if (hadSession) {
            runCatching { onSessionEndedHook?.invoke() }
        }
    }

    override fun setVolume(volume: Float) {
        val transport = activeTransport ?: return
        val clamped = volume.coerceIn(0f, 1f)
        val current = (mutableScreenState.value as? CastScreenState.Success)?.uiState
        if (current != null) {
            mutableScreenState.value = CastScreenState.Success(current.copy(volume = clamped))
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                transport.setVolume(clamped)
            }
        }
    }

    private fun observeActiveTransport(transport: RemoteMediaTransport) {
        transportStateJob?.cancel()
        transportStateJob = scope.launch {
            transport.snapshot.collect { snap ->
                if (activeTransport !== transport) return@collect
                if (!snap.connected) {
                    disconnect()
                    return@collect
                }
                updateConnectedUi(
                    device = CastDeviceUiModel(
                        id = transport.deviceId,
                        name = transport.deviceName,
                        protocol = transport.protocol,
                    ),
                    volume = snap.volume,
                )
            }
        }
    }

    private fun observeDiscoveredRoutes() {
        discoveryObserverJob?.cancel()
        discoveryObserverJob = scope.launch {
            combine(
                chromecastDiscovery.devices,
                dlnaDiscovery.dlnaDevices,
                activeRouteId,
                connectingRouteId,
            ) { ccDevices, dlnaDevices, selectedId, connectingId ->
                cachedChromecasts = ccDevices
                cachedDlnaDevices = dlnaDevices
                buildRouteList(ccDevices, dlnaDevices, selectedId, connectingId)
            }.collect { routes ->
                publishRoutes(routes)
            }
        }
    }

    private fun refreshCombinedRoutes() {
        val routes = buildRouteList(
            ccDevices = cachedChromecasts,
            dlnaDevices = cachedDlnaDevices,
            selectedId = activeRouteId.value,
            connectingId = connectingRouteId.value,
        )
        publishRoutes(routes)
    }

    private fun buildRouteList(
        ccDevices: List<ChromecastDevice>,
        dlnaDevices: List<DlnaRendererDevice>,
        selectedId: String?,
        connectingId: String?,
    ): List<CastRouteUiModel> {
        val ccModels = ccDevices.map { dev ->
            CastRouteUiModel(
                id = dev.id,
                name = dev.name,
                protocol = CastProtocol.CHROMECAST,
                description = dev.modelName ?: dev.host,
                selected = dev.id == selectedId,
                enabled = true,
                connecting = dev.id == connectingId,
            )
        }
        val dlnaModels = dlnaDevices.map { dev ->
            CastRouteUiModel(
                id = dev.id,
                name = dev.name,
                protocol = CastProtocol.DLNA,
                description = dev.modelName ?: dev.manufacturer ?: dev.host,
                selected = dev.id == selectedId,
                enabled = true,
                connecting = dev.id == connectingId,
            )
        }
        return (ccModels + dlnaModels)
            .sortedWith(compareByDescending<CastRouteUiModel> { it.selected }.thenBy { it.name.lowercase() })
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
                    if (cachedChromecasts.isEmpty() && cachedDlnaDevices.isEmpty()) {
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

    private fun updateConnectedUi(
        device: CastDeviceUiModel?,
        volume: Float,
    ) {
        mutableScreenState.value = CastScreenState.Success(
            CastUiState(
                isAvailable = true,
                isConnected = device != null,
                device = device,
                volume = volume.coerceIn(0f, 1f),
            ),
        )
    }

    companion object {
        private const val TAG = "FossCastRepo"
        private const val EMPTY_DISCOVERY_DELAY_MS = 3_500L
    }
}
