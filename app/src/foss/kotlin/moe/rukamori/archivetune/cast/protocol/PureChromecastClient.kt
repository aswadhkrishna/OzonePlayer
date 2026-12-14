/*
 * Ozone Player (2026)
 * Pure-Kotlin CastV2 (TLS port 8009 + org.json + minimal CastMessage wire framing) client.
 * Scoped strictly to the `foss` flavor (zero GMS / zero protobuf dependencies).
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.cast.protocol

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class ChromecastDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 8009,
    val modelName: String? = null,
)

data class PureCastPlaybackState(
    val isConnected: Boolean = false,
    val playerState: String = "IDLE",
    val idleReason: String? = null,
    val currentTimeMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val statusUpdatedAtMs: Long = 0L,
)

class PureChromecastClient {
    private val _playbackState = MutableStateFlow(PureCastPlaybackState())
    val playbackState: StateFlow<PureCastPlaybackState> = _playbackState.asStateFlow()

    private val lock = Any()
    private val requestId = AtomicInteger(1)

    @Volatile
    private var socket: SSLSocket? = null

    @Volatile
    private var outputStream: OutputStream? = null

    @Volatile
    private var readerThread: Thread? = null

    @Volatile
    private var heartbeatThread: Thread? = null

    @Volatile
    private var transportId: String? = null

    @Volatile
    private var appSessionId: String? = null

    @Volatile
    private var mediaSessionId: Long? = null

    @Volatile
    private var connected = false

    fun connect(device: ChromecastDevice): Boolean {
        disconnect()
        return runCatching {
            val sslContext = createCastTlsContext()
            val rawSocket = sslContext.socketFactory.createSocket() as SSLSocket
            rawSocket.connect(InetSocketAddress(device.host, device.port), CONNECT_TIMEOUT_MS)
            rawSocket.soTimeout = SOCKET_READ_TIMEOUT_MS
            rawSocket.startHandshake()

            synchronized(lock) {
                socket = rawSocket
                outputStream = rawSocket.outputStream
                connected = true
                transportId = null
                appSessionId = null
                mediaSessionId = null
            }

            _playbackState.value = PureCastPlaybackState(isConnected = true)
            startReaderLoop(rawSocket)
            startHeartbeatLoop()

            sendJson(RECEIVER_ID, NS_CONNECTION, JSONObject().put("type", "CONNECT"))
            sendJson(
                RECEIVER_ID,
                NS_RECEIVER,
                JSONObject()
                    .put("type", "LAUNCH")
                    .put("appId", DEFAULT_MEDIA_RECEIVER_APP_ID)
                    .put("requestId", requestId.getAndIncrement()),
            )

            // Wait briefly for RECEIVER_STATUS with transportId
            val deadline = System.currentTimeMillis() + 6_000L
            while (connected && transportId == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(50L)
            }

            val dest = transportId ?: return false
            sendJson(dest, NS_CONNECTION, JSONObject().put("type", "CONNECT"))
            true
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "PureChromecastClient failed to connect to %s", device.host)
            disconnect()
        }.getOrDefault(false)
    }

    fun load(
        mediaUrl: String,
        mimeType: String,
        title: String,
        artist: String,
        album: String,
        artworkUrl: String?,
        startPositionMs: Long,
        autoplay: Boolean = true,
    ): Boolean {
        val dest = transportId ?: return false
        val metadata = JSONObject()
            .put("metadataType", 3) // MusicTrackMediaMetadata
            .put("title", title.ifBlank { "Ozone Track" })
            .apply {
                if (artist.isNotBlank()) put("artist", artist)
                if (album.isNotBlank()) put("albumName", album)
                if (!artworkUrl.isNullOrBlank()) {
                    put("images", JSONArray().put(JSONObject().put("url", artworkUrl)))
                }
            }

        val media = JSONObject()
            .put("contentId", mediaUrl)
            .put("streamType", "BUFFERED")
            .put("contentType", mimeType)
            .put("metadata", metadata)

        val payload = JSONObject()
            .put("type", "LOAD")
            .put("requestId", requestId.getAndIncrement())
            .put("media", media)
            .put("autoplay", autoplay)
            .put("currentTime", (startPositionMs.coerceAtLeast(0L) / 1000.0))

        mediaSessionId = null
        return sendJson(dest, NS_MEDIA, payload)
    }

    fun play(): Boolean = sendMediaSessionCommand("PLAY")

    fun pause(): Boolean = sendMediaSessionCommand("PAUSE")

    fun stop(): Boolean = sendMediaSessionCommand("STOP")

    fun seek(positionMs: Long): Boolean {
        val dest = transportId ?: return false
        val mSid = mediaSessionId ?: return false
        val payload = JSONObject()
            .put("type", "SEEK")
            .put("requestId", requestId.getAndIncrement())
            .put("mediaSessionId", mSid)
            .put("currentTime", positionMs.coerceAtLeast(0L) / 1000.0)
        return sendJson(dest, NS_MEDIA, payload)
    }

    fun setVolume(volume: Float): Boolean {
        val clamped = volume.coerceIn(0f, 1f).toDouble()
        val payload = JSONObject()
            .put("type", "SET_VOLUME")
            .put("requestId", requestId.getAndIncrement())
            .put("volume", JSONObject().put("level", clamped))
        return sendJson(RECEIVER_ID, NS_RECEIVER, payload)
    }

    fun requestMediaStatus(): Boolean {
        val dest = transportId ?: return false
        val payload = JSONObject()
            .put("type", "GET_STATUS")
            .put("requestId", requestId.getAndIncrement())
        return sendJson(dest, NS_MEDIA, payload)
    }

    fun disconnect() {
        val prevTransport = transportId
        val prevSession = appSessionId
        if (connected && prevTransport != null) {
            runCatching {
                sendJson(prevTransport, NS_CONNECTION, JSONObject().put("type", "CLOSE"))
            }
        }
        if (connected && prevSession != null) {
            runCatching {
                sendJson(
                    RECEIVER_ID,
                    NS_RECEIVER,
                    JSONObject()
                        .put("type", "STOP")
                        .put("sessionId", prevSession)
                        .put("requestId", requestId.getAndIncrement()),
                )
            }
        }
        if (connected) {
            runCatching {
                sendJson(RECEIVER_ID, NS_CONNECTION, JSONObject().put("type", "CLOSE"))
            }
        }

        synchronized(lock) {
            connected = false
            transportId = null
            appSessionId = null
            mediaSessionId = null
            heartbeatThread?.interrupt()
            heartbeatThread = null
            readerThread?.interrupt()
            readerThread = null
            runCatching { outputStream?.close() }
            outputStream = null
            runCatching { socket?.close() }
            socket = null
        }
        _playbackState.value = PureCastPlaybackState(isConnected = false)
    }

    private fun sendMediaSessionCommand(type: String): Boolean {
        val dest = transportId ?: return false
        val mSid = mediaSessionId ?: return false
        val payload = JSONObject()
            .put("type", type)
            .put("requestId", requestId.getAndIncrement())
            .put("mediaSessionId", mSid)
        return sendJson(dest, NS_MEDIA, payload)
    }

    private fun startReaderLoop(sslSocket: SSLSocket) {
        val thread = Thread({
            val dis = DataInputStream(BufferedInputStream(sslSocket.inputStream, 8192))
            while (connected && !sslSocket.isClosed && !Thread.currentThread().isInterrupted) {
                try {
                    val length = dis.readInt()
                    if (length <= 0 || length > MAX_FRAME_BYTES) break
                    val frame = ByteArray(length)
                    dis.readFully(frame)
                    val msg = decodeCastMessage(frame) ?: continue
                    handleIncomingMessage(msg)
                } catch (_: EOFException) {
                    break
                } catch (err: Throwable) {
                    if (connected) {
                        Timber.tag(TAG).d(err, "PureChromecastClient reader ended")
                    }
                    break
                }
            }
            if (connected) {
                disconnect()
            }
        }, "OzoneCastV2-Reader").apply {
            isDaemon = true
            start()
        }
        readerThread = thread
    }

    private fun startHeartbeatLoop() {
        val thread = Thread({
            while (connected && !Thread.currentThread().isInterrupted) {
                try {
                    Thread.sleep(HEARTBEAT_INTERVAL_MS)
                    if (!connected) break
                    sendJson(RECEIVER_ID, NS_HEARTBEAT, JSONObject().put("type", "PING"))
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    break
                }
            }
        }, "OzoneCastV2-Heartbeat").apply {
            isDaemon = true
            start()
        }
        heartbeatThread = thread
    }

    private fun handleIncomingMessage(msg: CastWireMessage) {
        val jsonText = msg.payloadUtf8 ?: return
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return
        val type = obj.optString("type")

        when (msg.namespace) {
            NS_HEARTBEAT -> {
                if (type == "PING") {
                    sendJson(msg.sourceId, NS_HEARTBEAT, JSONObject().put("type", "PONG"))
                }
            }
            NS_CONNECTION -> {
                if (type == "CLOSE" && msg.sourceId == transportId) {
                    transportId = null
                    mediaSessionId = null
                }
            }
            NS_RECEIVER -> {
                if (type == "RECEIVER_STATUS") {
                    val status = obj.optJSONObject("status") ?: return
                    val volObj = status.optJSONObject("volume")
                    val level = volObj?.optDouble("level", -1.0)?.takeIf { it in 0.0..1.0 }?.toFloat()
                    val apps = status.optJSONArray("applications")
                    if (apps != null && apps.length() > 0) {
                        val app = apps.optJSONObject(0)
                        val tId = app?.optString("transportId")?.takeIf { it.isNotBlank() }
                        val sId = app?.optString("sessionId")?.takeIf { it.isNotBlank() }
                        if (tId != null) transportId = tId
                        if (sId != null) appSessionId = sId
                    }
                    if (level != null) {
                        _playbackState.value = _playbackState.value.copy(volume = level)
                    }
                }
            }
            NS_MEDIA -> {
                if (type == "MEDIA_STATUS") {
                    val statuses = obj.optJSONArray("status") ?: return
                    if (statuses.length() == 0) return
                    val st = statuses.optJSONObject(0) ?: return
                    if (st.has("mediaSessionId")) {
                        mediaSessionId = st.optLong("mediaSessionId")
                    }
                    val playerState = st.optString("playerState", "IDLE")
                    val idleReason = st.optString("idleReason").takeIf { it.isNotBlank() }
                    val currentTimeSec = st.optDouble("currentTime", 0.0)
                    val durationSec = st.optJSONObject("media")?.optDouble("duration", -1.0) ?: -1.0

                    val prev = _playbackState.value
                    _playbackState.value = prev.copy(
                        isConnected = true,
                        playerState = playerState,
                        idleReason = idleReason,
                        currentTimeMs = (currentTimeSec * 1000.0).toLong().coerceAtLeast(0L),
                        durationMs = if (durationSec > 0.0) (durationSec * 1000.0).toLong() else prev.durationMs,
                        statusUpdatedAtMs = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private fun sendJson(
        destinationId: String,
        namespace: String,
        payload: JSONObject,
    ): Boolean = synchronized(lock) {
        val out = outputStream ?: return false
        if (!connected) return false
        val encoded = encodeCastMessage(
            sourceId = SENDER_ID,
            destinationId = destinationId,
            namespace = namespace,
            payloadUtf8 = payload.toString(),
        )
        return runCatching {
            val len = encoded.size
            val frame = ByteArray(4 + len)
            frame[0] = ((len ushr 24) and 0xFF).toByte()
            frame[1] = ((len ushr 16) and 0xFF).toByte()
            frame[2] = ((len ushr 8) and 0xFF).toByte()
            frame[3] = (len and 0xFF).toByte()
            System.arraycopy(encoded, 0, frame, 4, len)
            out.write(frame)
            out.flush()
            true
        }.onFailure { err ->
            Timber.tag(TAG).w(err, "PureChromecastClient send failed on %s", namespace)
        }.getOrDefault(false)
    }

    private fun createCastTlsContext(): SSLContext {
        // Cast devices present self-signed device certificates on LAN port 8009.
        // This TrustManager is strictly isolated inside the `foss` flavor's CastV2 client.
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
    }

    internal data class CastWireMessage(
        val sourceId: String,
        val destinationId: String,
        val namespace: String,
        val payloadUtf8: String?,
    )

    companion object {
        private const val TAG = "PureChromecast"
        private const val SENDER_ID = "sender-0"
        private const val RECEIVER_ID = "receiver-0"
        private const val DEFAULT_MEDIA_RECEIVER_APP_ID = "CC1AD845"

        private const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
        private const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        private const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
        private const val NS_MEDIA = "urn:x-cast:com.google.cast.media"

        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val SOCKET_READ_TIMEOUT_MS = 20_000
        private const val HEARTBEAT_INTERVAL_MS = 5_000L
        private const val MAX_FRAME_BYTES = 2 * 1024 * 1024

        internal fun encodeCastMessage(
            sourceId: String,
            destinationId: String,
            namespace: String,
            payloadUtf8: String,
        ): ByteArray {
            val out = ByteArrayOutputStream(payloadUtf8.length + 128)
            // field 1: protocol_version = 0 (CASTV2_1_0)
            out.write(0x08)
            out.write(0x00)
            // field 2: source_id (string)
            writeStringField(out, 2, sourceId)
            // field 3: destination_id (string)
            writeStringField(out, 3, destinationId)
            // field 4: namespace (string)
            writeStringField(out, 4, namespace)
            // field 5: payload_type = 0 (STRING)
            out.write(0x28)
            out.write(0x00)
            // field 6: payload_utf8 (string)
            writeStringField(out, 6, payloadUtf8)
            return out.toByteArray()
        }

        private fun writeStringField(out: ByteArrayOutputStream, fieldNumber: Int, value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            writeVarint(out, (fieldNumber shl 3) or 2)
            writeVarint(out, bytes.size)
            out.write(bytes)
        }

        private fun writeVarint(out: ByteArrayOutputStream, value: Int) {
            var v = value
            while ((v and 0x7F.inv()) != 0) {
                out.write((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            out.write(v and 0x7F)
        }

        internal fun decodeCastMessage(data: ByteArray): CastWireMessage? {
            var pos = 0
            var sourceId = ""
            var destinationId = ""
            var namespace = ""
            var payloadUtf8: String? = null

            while (pos < data.size) {
                val (tag, nextPos) = readVarint(data, pos) ?: return null
                pos = nextPos
                val fieldNumber = tag ushr 3
                val wireType = tag and 0x07
                when (wireType) {
                    0 -> {
                        val (_, p) = readVarint(data, pos) ?: return null
                        pos = p
                    }
                    2 -> {
                        val (len, p) = readVarint(data, pos) ?: return null
                        if (len < 0 || p + len > data.size) return null
                        val str = String(data, p, len, Charsets.UTF_8)
                        when (fieldNumber) {
                            2 -> sourceId = str
                            3 -> destinationId = str
                            4 -> namespace = str
                            6 -> payloadUtf8 = str
                        }
                        pos = p + len
                    }
                    1 -> pos += 8
                    5 -> pos += 4
                    else -> return null
                }
            }
            return CastWireMessage(sourceId, destinationId, namespace, payloadUtf8)
        }

        private fun readVarint(data: ByteArray, start: Int): Pair<Int, Int>? {
            var pos = start
            var shift = 0
            var result = 0
            while (pos < data.size && shift <= 28) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) return result to pos
                shift += 7
            }
            return null
        }
    }
}
