/*
 * Ozone Player (2026)
 * Unified LAN cast discovery (SSDP/DLNA + MulticastLock lifecycle) shared by `gms` and `foss`.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates LAN SSDP discovery for UPnP/DLNA MediaRenderers and manages
 * [WifiManager.MulticastLock] (`setReferenceCounted(false)`) strictly while
 * the Cast output sheet is open / scanning.
 */
class UnifiedCastDiscovery(
    context: Context,
    private val dlnaClient: DlnaRendererClient = DlnaRendererClient {
        AndroidCastMediaPreparer.resolveWifiOrEthernetLanIpv4(context.applicationContext)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val lockGuard = Any()
    private val scanning = AtomicBoolean(false)

    private var scanJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val _dlnaDevices = MutableStateFlow<List<DlnaRendererDevice>>(emptyList())
    val dlnaDevices: StateFlow<List<DlnaRendererDevice>> = _dlnaDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    fun isLanConnected(): Boolean = isWifiOrEthernetConnected(appContext)

    fun startDiscovery() {
        if (!scanning.compareAndSet(false, true)) return

        if (!isLanConnected()) {
            _isScanning.value = false
            _dlnaDevices.value = emptyList()
            scanning.set(false)
            return
        }

        acquireMulticastLock()
        _isScanning.value = true

        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                while (isActive && scanning.get()) {
                    if (!isLanConnected()) {
                        _dlnaDevices.value = emptyList()
                        break
                    }
                    val found = runCatching {
                        dlnaClient.discoverRenderers(timeoutMs = SSDP_SCAN_TIMEOUT_MS)
                    }.onFailure { err ->
                        Timber.tag(TAG).w(err, "DLNA SSDP discovery pass failed")
                    }.getOrDefault(emptyList())

                    _dlnaDevices.value = found.sortedBy { it.name.lowercase() }
                    delay(SSDP_RESCAN_INTERVAL_MS)
                }
            } finally {
                _isScanning.value = false
                releaseMulticastLock()
            }
        }
    }

    fun stopDiscovery() {
        scanning.set(false)
        scanJob?.cancel()
        scanJob = null
        _isScanning.value = false
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        synchronized(lockGuard) {
            runCatching {
                val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
                val lock = multicastLock ?: wifiManager.createMulticastLock(MULTICAST_LOCK_TAG).apply {
                    setReferenceCounted(false)
                    multicastLock = this
                }
                if (!lock.isHeld) {
                    lock.acquire()
                }
            }.onFailure { err ->
                Timber.tag(TAG).w(err, "Unable to acquire WifiManager.MulticastLock")
            }
        }
    }

    private fun releaseMulticastLock() {
        synchronized(lockGuard) {
            runCatching {
                val lock = multicastLock
                if (lock != null && lock.isHeld) {
                    lock.release()
                }
            }.onFailure { err ->
                Timber.tag(TAG).w(err, "Unable to release WifiManager.MulticastLock")
            }
        }
    }

    companion object {
        private const val TAG = "UnifiedCastDiscovery"
        private const val MULTICAST_LOCK_TAG = "OzoneCastDiscovery"
        private const val SSDP_SCAN_TIMEOUT_MS = 2_200
        private const val SSDP_RESCAN_INTERVAL_MS = 5_500L

        fun isWifiOrEthernetConnected(context: Context): Boolean {
            val cm = runCatching {
                context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            }.getOrNull()
            if (cm != null) {
                val active = cm.allNetworks.any { network ->
                    val caps = cm.getNetworkCapabilities(network) ?: return@any false
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                }
                if (active) return true
            }
            return AndroidCastMediaPreparer.resolveWifiOrEthernetLanIpv4(context) != null
        }
    }
}
