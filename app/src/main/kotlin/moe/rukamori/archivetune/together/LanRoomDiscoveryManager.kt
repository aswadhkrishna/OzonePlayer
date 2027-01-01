/*
 * Ozone Player (2026)
 * Native LAN room discovery for Listen Together (NSD/mDNS + UDP beacon fallback).
 * Zero external dependencies, zero GMS imports, zero Location permissions.
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

enum class LanDiscoverySource {
    NSD,
    UDP,
    BOTH,
}

@Serializable
data class LanRoomBeacon(
    val v: Int = 1,
    val sid: String,
    val key: String,
    val room: String,
    val host: String,
    val port: Int,
    val track: String = "",
    val count: Int = 1,
    val appr: Boolean = true,
)

data class DiscoveredLanRoom(
    val sessionId: String,
    val sessionKey: String,
    val roomCode: String,
    val hostName: String,
    val hostAddress: String,
    val port: Int,
    val currentTrackTitle: String,
    val listenerCount: Int,
    val requireApproval: Boolean,
    val lastSeenMs: Long,
    val source: LanDiscoverySource = LanDiscoverySource.UDP,
) {
    val endpointKey: String get() = "$hostAddress:$port"

    fun toJoinInfo(): TogetherJoinInfo =
        TogetherJoinInfo(
            host = hostAddress,
            port = port,
            sessionId = sessionId,
            sessionKey = sessionKey,
        )

    fun toDeepLink(): String = toJoinInfo().toDeepLink()
}

/**
 * Pure JVM-testable codec and merge/expiry logic for LAN discovery beacons.
 */
object LanRoomDiscoveryCodec {
    const val MAX_HOST_NAME_CHARS = 32
    const val MAX_TRACK_TITLE_CHARS = 40
    const val DEFAULT_STALE_TIMEOUT_MS = 6_000L

    private val beaconJson =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

    fun encodeBeacon(beacon: LanRoomBeacon): String =
        beaconJson.encodeToString(LanRoomBeacon.serializer(), beacon)

    fun decodeBeacon(raw: String): LanRoomBeacon? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        val decoded =
            runCatching {
                beaconJson.decodeFromString(LanRoomBeacon.serializer(), trimmed)
            }.getOrNull() ?: return null
        if (decoded.sid.isBlank() || decoded.key.isBlank()) return null
        if (decoded.port !in 1..65535) return null
        return decoded.copy(
            room = decoded.room.trim().ifBlank { shortRoomCode(decoded.sid) },
            host = sanitizeHostName(decoded.host),
            track = truncateTrackTitle(decoded.track),
            count = decoded.count.coerceAtLeast(1),
        )
    }

    fun sanitizeHostName(raw: String?): String {
        val cleaned = raw?.trim().orEmpty().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return "Listener"
        return if (cleaned.length <= MAX_HOST_NAME_CHARS) {
            cleaned
        } else {
            cleaned.take(MAX_HOST_NAME_CHARS - 1).trimEnd() + "\u2026"
        }
    }

    fun truncateTrackTitle(raw: String?): String {
        val cleaned = raw?.trim().orEmpty().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return ""
        return if (cleaned.length <= MAX_TRACK_TITLE_CHARS) {
            cleaned
        } else {
            cleaned.take(MAX_TRACK_TITLE_CHARS - 1).trimEnd() + "\u2026"
        }
    }

    fun shortRoomCode(sessionId: String): String {
        val alnum = sessionId.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        return if (alnum.length >= 6) alnum.take(6) else alnum.padEnd(6, '0')
    }

    fun mergeRoom(
        existing: List<DiscoveredLanRoom>,
        incoming: DiscoveredLanRoom,
        nowMs: Long,
        selfAddresses: Set<String> = emptySet(),
        staleAfterMs: Long = DEFAULT_STALE_TIMEOUT_MS,
    ): List<DiscoveredLanRoom> {
        val pruned = pruneStale(existing, nowMs, staleAfterMs)
        val ip = incoming.hostAddress.trim()
        if (ip.isEmpty() || ip == "127.0.0.1" || ip == "0.0.0.0" || ip in selfAddresses) {
            return pruned
        }
        val key = incoming.endpointKey
        val previous = pruned.firstOrNull { it.endpointKey == key }
        val merged =
            if (previous != null) {
                val combinedSource =
                    if (previous.source == incoming.source) previous.source else LanDiscoverySource.BOTH
                incoming.copy(
                    hostName = incoming.hostName.ifBlank { previous.hostName },
                    currentTrackTitle = incoming.currentTrackTitle.ifBlank { previous.currentTrackTitle },
                    lastSeenMs = maxOf(previous.lastSeenMs, incoming.lastSeenMs),
                    source = combinedSource,
                )
            } else {
                incoming
            }
        return (pruned.filterNot { it.endpointKey == key } + merged)
            .sortedWith(compareBy<DiscoveredLanRoom> { it.hostName.lowercase() }.thenBy { it.roomCode })
    }

    fun pruneStale(
        rooms: List<DiscoveredLanRoom>,
        nowMs: Long,
        staleAfterMs: Long = DEFAULT_STALE_TIMEOUT_MS,
    ): List<DiscoveredLanRoom> =
        rooms.filter { room -> nowMs - room.lastSeenMs <= staleAfterMs }
}

/**
 * Coordinates dual-strategy LAN room discovery and advertising:
 * - Primary: Android [NsdManager] (mDNS `_ozone-together._tcp.`) with TXT metadata
 * - Secondary: Lightweight UDP JSON beacon + `"OZONE_DISCOVER"` instant probe on port `42118`
 *
 * Strictly manages [WifiManager.MulticastLock] and sockets so scanning consumes zero
 * battery when inactive or after leaving the screen.
 */
class LanRoomDiscoveryManager(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val lockGuard = Any()

    // Scanner state
    private val scanning = AtomicBoolean(false)
    private var nsdDiscoveryJob: Job? = null
    private var udpScanJob: Job? = null
    private var pruneJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var udpScanSocket: DatagramSocket? = null
    private var resolveChannel: Channel<NsdServiceInfo>? = null
    private val roomsLock = Any()

    // Advertiser state
    private val advertising = AtomicBoolean(false)
    private val currentBeaconRef = AtomicReference<LanRoomBeacon?>(null)
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var udpBeaconJob: Job? = null
    private var udpProbeReplyJob: Job? = null
    private var udpAdvertiseSocket: DatagramSocket? = null

    private val _discoveredRooms = MutableStateFlow<List<DiscoveredLanRoom>>(emptyList())
    val discoveredRooms: StateFlow<List<DiscoveredLanRoom>> = _discoveredRooms.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    // region Advertising (Host)

    fun startAdvertising(
        sessionId: String,
        sessionKey: String,
        hostName: String,
        port: Int,
        trackTitle: String?,
        listenerCount: Int,
        requireApproval: Boolean,
    ) {
        val beacon =
            LanRoomBeacon(
                sid = sessionId,
                key = sessionKey,
                room = LanRoomDiscoveryCodec.shortRoomCode(sessionId),
                host = LanRoomDiscoveryCodec.sanitizeHostName(hostName),
                port = port,
                track = LanRoomDiscoveryCodec.truncateTrackTitle(trackTitle),
                count = listenerCount.coerceAtLeast(1),
                appr = requireApproval,
            )
        stopAdvertising()
        currentBeaconRef.set(beacon)
        advertising.set(true)

        registerNsdService(beacon)
        startUdpAdvertiser()
    }

    fun updateAdvertisedState(
        trackTitle: String?,
        listenerCount: Int,
        requireApproval: Boolean,
    ) {
        val current = currentBeaconRef.get() ?: return
        val updated =
            current.copy(
                track = LanRoomDiscoveryCodec.truncateTrackTitle(trackTitle),
                count = listenerCount.coerceAtLeast(1),
                appr = requireApproval,
            )
        if (updated == current) return
        currentBeaconRef.set(updated)
    }

    fun stopAdvertising() {
        advertising.set(false)
        currentBeaconRef.set(null)

        udpBeaconJob?.cancel()
        udpBeaconJob = null
        udpProbeReplyJob?.cancel()
        udpProbeReplyJob = null

        runCatching { udpAdvertiseSocket?.close() }
        udpAdvertiseSocket = null

        unregisterNsdService()
    }

    private fun registerNsdService(beacon: LanRoomBeacon) {
        runCatching {
            val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val info =
                NsdServiceInfo().apply {
                    serviceName = "Ozone-${beacon.room}"
                    serviceType = NSD_SERVICE_TYPE
                    port = beacon.port
                    setAttribute(ATTR_SID, beacon.sid)
                    setAttribute(ATTR_KEY, beacon.key)
                    setAttribute(ATTR_ROOM, beacon.room)
                    setAttribute(ATTR_HOST, beacon.host)
                    setAttribute(ATTR_TRACK, beacon.track)
                    setAttribute(ATTR_COUNT, beacon.count.toString())
                    setAttribute(ATTR_APPROVAL, if (beacon.appr) "1" else "0")
                }
            val listener =
                object : NsdManager.RegistrationListener {
                    override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        Timber.tag(TAG).w("NSD registration failed code=$errorCode")
                    }

                    override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        Timber.tag(TAG).w("NSD unregistration failed code=$errorCode")
                    }

                    override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                        Timber.tag(TAG).d("NSD room registered: ${serviceInfo.serviceName}")
                    }

                    override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                        Timber.tag(TAG).d("NSD room unregistered: ${serviceInfo.serviceName}")
                    }
                }
            nsdRegistrationListener = listener
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "Unable to register NSD service")
        }
    }

    private fun unregisterNsdService() {
        val listener = nsdRegistrationListener ?: return
        nsdRegistrationListener = null
        runCatching {
            val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsd.unregisterService(listener)
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "Unable to unregister NSD service")
        }
    }

    private fun startUdpAdvertiser() {
        val socket =
            runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(UDP_DISCOVERY_PORT))
                }
            }.onFailure { err ->
                Timber.tag(TAG).w(err, "UDP discovery bind failed on $UDP_DISCOVERY_PORT; using send-only fallback")
            }.getOrElse {
                runCatching {
                    DatagramSocket().apply {
                        broadcast = true
                    }
                }.getOrNull()
            } ?: return
        udpAdvertiseSocket = socket

        udpBeaconJob =
            scope.launch {
                try {
                    while (isActive && advertising.get()) {
                        val beacon = currentBeaconRef.get() ?: break
                        val bytes = LanRoomDiscoveryCodec.encodeBeacon(beacon).toByteArray(Charsets.UTF_8)
                        val targets = collectBroadcastAddresses()
                        targets.forEach { addr ->
                            runCatching {
                                socket.send(DatagramPacket(bytes, bytes.size, addr, UDP_DISCOVERY_PORT))
                            }
                        }
                        delay(BEACON_INTERVAL_MS)
                    }
                } finally {
                    // Socket closed by stopAdvertising()
                }
            }

        if (socket.localPort == UDP_DISCOVERY_PORT) {
            udpProbeReplyJob =
                scope.launch {
                    val buf = ByteArray(1024)
                    while (isActive && advertising.get()) {
                        val packet = DatagramPacket(buf, buf.size)
                        val received =
                            runCatching {
                                socket.receive(packet)
                                true
                            }.getOrDefault(false)
                        if (!received) break
                        val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8).trim()
                        if (payload == DISCOVER_PROBE) {
                            val beacon = currentBeaconRef.get() ?: continue
                            val replyBytes = LanRoomDiscoveryCodec.encodeBeacon(beacon).toByteArray(Charsets.UTF_8)
                            runCatching {
                                socket.send(DatagramPacket(replyBytes, replyBytes.size, packet.address, packet.port))
                            }
                        }
                    }
                }
        }
    }

    // endregion

    // region Scanning (Joiner)

    fun startScanning() {
        if (!scanning.compareAndSet(false, true)) return
        _isScanning.value = true
        synchronized(roomsLock) {
            _discoveredRooms.value = emptyList()
        }
        acquireMulticastLock()

        val channel = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        resolveChannel = channel

        nsdDiscoveryJob =
            scope.launch {
                try {
                    startNsdDiscovery(channel)
                    val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
                    if (nsd != null) {
                        for (serviceInfo in channel) {
                            if (!isActive || !scanning.get()) break
                            resolveSingleNsdService(nsd, serviceInfo)
                        }
                    }
                } finally {
                    stopNsdDiscoveryInternal()
                }
            }

        udpScanJob =
            scope.launch {
                runUdpScannerLoop()
            }

        pruneJob =
            scope.launch {
                while (isActive && scanning.get()) {
                    delay(PRUNE_INTERVAL_MS)
                    val now = System.currentTimeMillis()
                    synchronized(roomsLock) {
                        val pruned = LanRoomDiscoveryCodec.pruneStale(_discoveredRooms.value, now)
                        if (pruned.size != _discoveredRooms.value.size) {
                            _discoveredRooms.value = pruned
                        }
                    }
                }
            }
    }

    fun stopScanning() {
        scanning.set(false)
        _isScanning.value = false

        nsdDiscoveryJob?.cancel()
        nsdDiscoveryJob = null
        udpScanJob?.cancel()
        udpScanJob = null
        pruneJob?.cancel()
        pruneJob = null

        resolveChannel?.close()
        resolveChannel = null

        runCatching { udpScanSocket?.close() }
        udpScanSocket = null

        stopNsdDiscoveryInternal()
        releaseMulticastLock()
    }

    fun release() {
        stopScanning()
        stopAdvertising()
    }

    private fun startNsdDiscovery(channel: Channel<NsdServiceInfo>) {
        runCatching {
            val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val listener =
                object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) {
                        Timber.tag(TAG).d("NSD discovery started for $regType")
                    }

                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        if (!scanning.get()) return
                        if (serviceInfo.serviceType.contains("ozone-together", ignoreCase = true)) {
                            channel.trySend(serviceInfo)
                        }
                    }

                    override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                        Timber.tag(TAG).d("NSD service lost: ${serviceInfo.serviceName}")
                    }

                    override fun onDiscoveryStopped(serviceType: String) {
                        Timber.tag(TAG).d("NSD discovery stopped")
                    }

                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                        Timber.tag(TAG).w("NSD startDiscovery failed code=$errorCode")
                    }

                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                        Timber.tag(TAG).w("NSD stopDiscovery failed code=$errorCode")
                    }
                }
            nsdDiscoveryListener = listener
            nsd.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "Unable to start NSD discovery")
        }
    }

    private fun stopNsdDiscoveryInternal() {
        val listener = nsdDiscoveryListener ?: return
        nsdDiscoveryListener = null
        runCatching {
            val nsd = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsd.stopServiceDiscovery(listener)
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "Unable to stop NSD discovery")
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveSingleNsdService(
        nsd: NsdManager,
        serviceInfo: NsdServiceInfo,
    ) {
        withTimeoutOrNull(2_500L) {
            suspendCancellableCoroutine<Unit> { cont ->
                val done = AtomicBoolean(false)
                runCatching {
                    nsd.resolveService(
                        serviceInfo,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                if (done.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(Unit)
                                }
                            }

                            override fun onServiceResolved(info: NsdServiceInfo) {
                                handleResolvedNsdService(info)
                                if (done.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(Unit)
                                }
                            }
                        },
                    )
                }.onFailure {
                    if (done.compareAndSet(false, true) && cont.isActive) {
                        cont.resume(Unit)
                    }
                }
            }
        }
    }

    private fun handleResolvedNsdService(info: NsdServiceInfo) {
        val hostAddress =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                    ?: info.hostAddresses.firstOrNull()?.hostAddress
            } else {
                @Suppress("DEPRECATION")
                info.host?.hostAddress
            }?.trim().orEmpty()
        if (hostAddress.isEmpty()) return

        val attrs = info.attributes
        val sid = attrs[ATTR_SID]?.toString(Charsets.UTF_8)?.trim().orEmpty()
        val key = attrs[ATTR_KEY]?.toString(Charsets.UTF_8)?.trim().orEmpty()
        if (sid.isEmpty() || key.isEmpty() || info.port !in 1..65535) return

        val room =
            DiscoveredLanRoom(
                sessionId = sid,
                sessionKey = key,
                roomCode = attrs[ATTR_ROOM]?.toString(Charsets.UTF_8)?.trim().orEmpty()
                    .ifBlank { LanRoomDiscoveryCodec.shortRoomCode(sid) },
                hostName = LanRoomDiscoveryCodec.sanitizeHostName(attrs[ATTR_HOST]?.toString(Charsets.UTF_8)),
                hostAddress = hostAddress,
                port = info.port,
                currentTrackTitle = LanRoomDiscoveryCodec.truncateTrackTitle(attrs[ATTR_TRACK]?.toString(Charsets.UTF_8)),
                listenerCount = attrs[ATTR_COUNT]?.toString(Charsets.UTF_8)?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                requireApproval = attrs[ATTR_APPROVAL]?.toString(Charsets.UTF_8) == "1",
                lastSeenMs = System.currentTimeMillis(),
                source = LanDiscoverySource.NSD,
            )
        recordDiscoveredRoom(room)
    }

    private suspend fun runUdpScannerLoop() {
        val socket =
            runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = UDP_RECEIVE_TIMEOUT_MS
                    bind(InetSocketAddress(0))
                }
            }.getOrNull() ?: return
        udpScanSocket = socket

        val passiveListenerSocket =
            runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = UDP_RECEIVE_TIMEOUT_MS
                    bind(InetSocketAddress(UDP_DISCOVERY_PORT))
                }
            }.getOrNull()

        val passiveJob =
            if (passiveListenerSocket != null) {
                scope.launch {
                    val buf = ByteArray(2048)
                    try {
                        while (isActive && scanning.get()) {
                            val packet = DatagramPacket(buf, buf.size)
                            val ok =
                                runCatching {
                                    passiveListenerSocket.receive(packet)
                                    true
                                }.getOrDefault(false)
                            if (!ok) continue
                            handleUdpPacket(packet)
                        }
                    } finally {
                        runCatching { passiveListenerSocket.close() }
                    }
                }
            } else {
                null
            }

        val probeBytes = DISCOVER_PROBE.toByteArray(Charsets.UTF_8)
        val buf = ByteArray(2048)
        var lastProbeMs = 0L
        try {
            while (currentCoroutineContext().isActive && scanning.get()) {
                val now = System.currentTimeMillis()
                if (now - lastProbeMs >= PROBE_INTERVAL_MS) {
                    lastProbeMs = now
                    val targets = collectBroadcastAddresses()
                    targets.forEach { addr ->
                        runCatching {
                            socket.send(DatagramPacket(probeBytes, probeBytes.size, addr, UDP_DISCOVERY_PORT))
                        }
                    }
                }
                val packet = DatagramPacket(buf, buf.size)
                val ok =
                    runCatching {
                        socket.receive(packet)
                        true
                    }.getOrDefault(false)
                if (ok) {
                    handleUdpPacket(packet)
                }
            }
        } finally {
            passiveJob?.cancel()
            runCatching { passiveListenerSocket?.close() }
            runCatching { socket.close() }
            if (udpScanSocket === socket) {
                udpScanSocket = null
            }
        }
    }

    private fun handleUdpPacket(packet: DatagramPacket) {
        val raw = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
        val beacon = LanRoomDiscoveryCodec.decodeBeacon(raw) ?: return
        val ip = packet.address?.hostAddress?.trim().orEmpty()
        if (ip.isEmpty()) return
        val room =
            DiscoveredLanRoom(
                sessionId = beacon.sid,
                sessionKey = beacon.key,
                roomCode = beacon.room,
                hostName = beacon.host,
                hostAddress = ip,
                port = beacon.port,
                currentTrackTitle = beacon.track,
                listenerCount = beacon.count,
                requireApproval = beacon.appr,
                lastSeenMs = System.currentTimeMillis(),
                source = LanDiscoverySource.UDP,
            )
        recordDiscoveredRoom(room)
    }

    private fun recordDiscoveredRoom(room: DiscoveredLanRoom) {
        val selfAddresses = collectLocalIpv4Addresses()
        val now = System.currentTimeMillis()
        synchronized(roomsLock) {
            _discoveredRooms.value =
                LanRoomDiscoveryCodec.mergeRoom(
                    existing = _discoveredRooms.value,
                    incoming = room,
                    nowMs = now,
                    selfAddresses = selfAddresses,
                )
        }
    }

    // endregion

    // region Network & Lock Helpers

    private fun acquireMulticastLock() {
        synchronized(lockGuard) {
            runCatching {
                val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
                val lock =
                    multicastLock ?: wifiManager.createMulticastLock(MULTICAST_LOCK_TAG).apply {
                        setReferenceCounted(false)
                        multicastLock = this
                    }
                if (!lock.isHeld) {
                    lock.acquire()
                }
            }.onFailure { err ->
                Timber.tag(TAG).w(err, "Unable to acquire MulticastLock")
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
                Timber.tag(TAG).w(err, "Unable to release MulticastLock")
            }
        }
    }

    private fun collectBroadcastAddresses(): Set<InetAddress> {
        val result = LinkedHashSet<InetAddress>()
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (ifaceAddr in iface.interfaceAddresses) {
                    val broadcast = ifaceAddr.broadcast
                    if (broadcast is Inet4Address) {
                        result.add(broadcast)
                    }
                }
            }
        }
        return result
    }

    private fun collectLocalIpv4Addresses(): Set<String> {
        val result = HashSet<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address) {
                        addr.hostAddress?.let { result.add(it) }
                    }
                }
            }
        }
        return result
    }

    // endregion

    companion object {
        private const val TAG = "LanRoomDiscovery"
        private const val MULTICAST_LOCK_TAG = "ozone_together_lan_radar"
        const val NSD_SERVICE_TYPE = "_ozone-together._tcp."
        const val UDP_DISCOVERY_PORT = 42118
        const val DISCOVER_PROBE = "OZONE_DISCOVER"
        const val BEACON_INTERVAL_MS = 1_500L
        const val PROBE_INTERVAL_MS = 2_000L
        const val PRUNE_INTERVAL_MS = 1_500L
        private const val UDP_RECEIVE_TIMEOUT_MS = 700

        private const val ATTR_SID = "sid"
        private const val ATTR_KEY = "key"
        private const val ATTR_ROOM = "room"
        private const val ATTR_HOST = "host"
        private const val ATTR_TRACK = "track"
        private const val ATTR_COUNT = "count"
        private const val ATTR_APPROVAL = "appr"
    }
}
