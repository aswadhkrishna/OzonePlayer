/*
 * Ozone Player (2026)
 * Pure-Android NsdManager mDNS discovery for Chromecast (`_googlecast._tcp.`) in the `foss` flavor.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

@Suppress("DEPRECATION")
class FossChromecastDiscovery(
    context: Context,
) {
    private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val discovered = ConcurrentHashMap<String, ChromecastDevice>()
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolving = AtomicBoolean(false)

    private val _devices = MutableStateFlow<List<ChromecastDevice>>(emptyList())
    val devices: StateFlow<List<ChromecastDevice>> = _devices.asStateFlow()

    @Volatile
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun start() {
        val manager = nsdManager ?: return
        if (discoveryListener != null) return

        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                Timber.tag(TAG).w("mDNS start discovery failed (%d)", errorCode)
                stop()
            }

            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
                Timber.tag(TAG).w("mDNS stop discovery failed (%d)", errorCode)
            }

            override fun onDiscoveryStarted(serviceType: String?) {
                Timber.tag(TAG).d("mDNS discovery started for %s", serviceType)
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                Timber.tag(TAG).d("mDNS discovery stopped for %s", serviceType)
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_googlecast", ignoreCase = true)) return
                resolveQueue.offer(serviceInfo)
                drainResolveQueue()
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val serviceName = serviceInfo.serviceName ?: return
                val removed = discovered.entries.removeAll { (key, dev) ->
                    key == serviceName || dev.name == serviceName
                }
                if (removed) {
                    publishDevices()
                }
            }
        }

        discoveryListener = listener
        runCatching {
            manager.discoverServices(GOOGLE_CAST_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "Unable to start NsdManager Chromecast discovery")
            discoveryListener = null
        }
    }

    fun stop() {
        val manager = nsdManager
        val listener = discoveryListener
        discoveryListener = null
        resolveQueue.clear()
        resolving.set(false)
        if (manager != null && listener != null) {
            runCatching { manager.stopServiceDiscovery(listener) }
        }
    }

    private fun drainResolveQueue() {
        val manager = nsdManager ?: return
        if (!resolving.compareAndSet(false, true)) return
        val next = resolveQueue.poll()
        if (next == null) {
            resolving.set(false)
            return
        }

        runCatching {
            manager.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                        resolving.set(false)
                        if (discoveryListener != null) drainResolveQueue()
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        handleResolvedService(serviceInfo)
                        resolving.set(false)
                        if (discoveryListener != null) drainResolveQueue()
                    }
                },
            )
        }.onFailure {
            resolving.set(false)
        }
    }

    private fun handleResolvedService(info: NsdServiceInfo) {
        val host = info.host?.hostAddress?.takeIf { it.isNotBlank() } ?: return
        val port = info.port.takeIf { it > 0 } ?: 8009
        val attrs = info.attributes
        val friendlyName = attrs["fn"]?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }
            ?: info.serviceName
            ?: host
        val modelName = attrs["md"]?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }
        val uuid = attrs["id"]?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "${info.serviceName}@$host"
        val deviceId = "cc:$uuid"

        discovered[info.serviceName ?: deviceId] = ChromecastDevice(
            id = deviceId,
            name = friendlyName,
            host = host,
            port = port,
            modelName = modelName,
        )
        publishDevices()
    }

    private fun publishDevices() {
        _devices.value = discovered.values
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    companion object {
        private const val TAG = "FossCastDiscovery"
        private const val GOOGLE_CAST_SERVICE_TYPE = "_googlecast._tcp."
    }
}
