/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey

@Immutable
data class TogetherChatPeer(
    val participantId: String,
    val displayName: String,
    val isHost: Boolean,
    val e2eePublicKey: String,
    val e2eeReady: Boolean,
    val safetyCode: String?,
    val unreadCount: Int = 0,
    val isTypingInDm: Boolean = false,
    val lastMessagePreview: String? = null,
    val lastMessageAtMs: Long? = null,
)

@Immutable
data class TogetherChatMessageItem(
    val messageId: String,
    val threadId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val sentAtMs: Long,
    val isFromMe: Boolean,
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToPreview: String? = null,
    val sharedTrack: TogetherTrack? = null,
    val reactions: Map<String, List<String>> = emptyMap(), // emoji -> list of senderIds
)

@Immutable
data class TogetherChatState(
    val active: Boolean = false,
    val sessionId: String = "",
    val selfParticipantId: String = "",
    val selfDisplayName: String = "",
    val isHost: Boolean = false,
    val roomEncryptedReady: Boolean = false,
    val roomSafetyCode: String? = null,
    val roomUnreadCount: Int = 0,
    val roomLastMessagePreview: String? = null,
    val roomLastMessageAtMs: Long? = null,
    val roomTypingPeerNames: List<String> = emptyList(),
    val peers: List<TogetherChatPeer> = emptyList(),
    val threads: Map<String, List<TogetherChatMessageItem>> = emptyMap(),
    val activeOpenThreadId: String? = null,
) {
    val totalUnreadCount: Int
        get() = roomUnreadCount + peers.sumOf { it.unreadCount }

    companion object {
        const val RoomThreadId = "room"

        fun dmThreadId(peerParticipantId: String): String = "dm:$peerParticipantId"
    }
}

class TogetherChatManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(TogetherChatState())
    val state: StateFlow<TogetherChatState> = _state.asStateFlow()

    private val lock = Any()
    private var identity: TogetherE2eeIdentity? = null
    private var transportSend: ((TogetherMessage) -> Unit)? = null
    private var currentSessionId: String = ""
    private var selfParticipantId: String = ""
    private var selfDisplayName: String = ""
    private var isHostRole: Boolean = false

    private val roomKeys = ConcurrentHashMap<Int, SecretKey>()
    private var currentRoomKeyVersion: Int = 1
    private val roomKeySharedTo = ConcurrentHashMap<String, Int>() // participantId -> version
    private val dmKeys = ConcurrentHashMap<String, SecretKey>() // participantId -> SecretKey
    private val peerEntries = ConcurrentHashMap<String, TogetherChatPeer>()
    private val threadsMap = ConcurrentHashMap<String, List<TogetherChatMessageItem>>()
    private val unreadCounts = ConcurrentHashMap<String, Int>()
    private val roomTypingPeers = ConcurrentHashMap<String, Long>()
    private val dmTypingPeers = ConcurrentHashMap<String, Long>()
    private val pendingKeyShares = mutableListOf<ChatRoomKeyShare>()
    private var typingCleanupJob: Job? = null
    private var openThreadId: String? = null

    fun startSession(
        sessionId: String,
        isHost: Boolean,
        selfDisplayName: String,
        selfParticipantId: String? = null,
        transportSend: (TogetherMessage) -> Unit,
    ): String {
        val freshIdentity = TogetherCrypto.generateIdentityKeyPair()
        synchronized(lock) {
            clearInternal()
            this.identity = freshIdentity
            this.transportSend = transportSend
            this.currentSessionId = sessionId
            this.isHostRole = isHost
            this.selfDisplayName = selfDisplayName.trim().ifBlank { if (isHost) "Host" else "Guest" }
            this.selfParticipantId = selfParticipantId.orEmpty()

            if (isHost) {
                val roomKey = TogetherCrypto.generateRoomAesKey()
                roomKeys[1] = roomKey
                currentRoomKeyVersion = 1
            }

            publishStateLocked()
        }
        startTypingExpiryLoop()
        return freshIdentity.publicKeyBase64
    }

    fun updateSelfDisplayName(displayName: String) {
        synchronized(lock) {
            if (_state.value.active) {
                selfDisplayName = displayName.trim().ifBlank { selfDisplayName }
                publishStateLocked()
            }
        }
    }

    fun stopSession() {
        typingCleanupJob?.cancel()
        typingCleanupJob = null
        synchronized(lock) {
            clearInternal()
            _state.value = TogetherChatState()
        }
    }

    fun setOpenThread(threadId: String?) {
        synchronized(lock) {
            openThreadId = threadId
            if (threadId != null) {
                unreadCounts.remove(threadId)
            }
            publishStateLocked()
        }
    }

    fun resolvePeerThreadId(
        participantId: String,
        isHostParticipant: Boolean,
    ): String? {
        synchronized(lock) {
            if (isHostParticipant) {
                val hostPeer = peerEntries.values.firstOrNull { it.isHost } ?: return null
                return TogetherChatState.dmThreadId(hostPeer.participantId)
            }
            if (participantId == selfParticipantId) return null
            if (peerEntries.containsKey(participantId)) {
                return TogetherChatState.dmThreadId(participantId)
            }
            return null
        }
    }

    fun onParticipantLeft(participantId: String) {
        synchronized(lock) {
            if (currentSessionId.isBlank()) return
            peerEntries.remove(participantId)
            dmKeys.remove(participantId)
            roomKeySharedTo.remove(participantId)
            roomTypingPeers.remove(participantId)
            dmTypingPeers.remove(participantId)
            if (isHostRole) {
                rotateRoomKeyLocked()
            }
            publishStateLocked()
        }
    }

    fun onChatMessageEvent(message: TogetherMessage) {
        when (message) {
            is ServerWelcome -> {
                synchronized(lock) {
                    if (message.sessionId != currentSessionId) return
                    selfParticipantId = message.participantId
                    // Re-derive DM keys and process any buffered room key shares now that we know our participantId
                    peerEntries.values.forEach { peer ->
                        deriveDmKeyLocked(peer.participantId, peer.e2eePublicKey)?.let { key ->
                            dmKeys[peer.participantId] = key
                            peerEntries[peer.participantId] =
                                peer.copy(
                                    e2eeReady = true,
                                    safetyCode = computeSafetyCodeLocked(peer.e2eePublicKey),
                                )
                        }
                    }
                    if (isHostRole) {
                        shareCurrentRoomKeyWithAllPeersLocked()
                    } else {
                        flushPendingRoomKeySharesLocked()
                    }
                    publishStateLocked()
                }
            }

            is ChatKeyDirectory -> {
                synchronized(lock) {
                    if (message.sessionId != currentSessionId) return
                    message.keys.forEach { entry ->
                        registerPeerKeyLocked(entry)
                    }
                    if (!isHostRole) {
                        flushPendingRoomKeySharesLocked()
                    }
                    publishStateLocked()
                }
            }

            is ChatKeyAnnounce -> {
                synchronized(lock) {
                    if (message.sessionId != currentSessionId) return
                    registerPeerKeyLocked(
                        TogetherChatParticipantKey(
                            participantId = message.participantId,
                            displayName = message.displayName,
                            isHost = message.isHost,
                            e2eePublicKey = message.e2eePublicKey,
                        ),
                    )
                    if (!isHostRole) {
                        flushPendingRoomKeySharesLocked()
                    }
                    publishStateLocked()
                }
            }

            is ChatRoomKeyShare -> {
                synchronized(lock) {
                    if (message.sessionId != currentSessionId) return
                    if (selfParticipantId.isBlank()) {
                        pendingKeyShares.add(message)
                        return
                    }
                    unwrapAndStoreRoomKeyLocked(message)
                    publishStateLocked()
                }
            }

            is ChatPacket -> {
                synchronized(lock) {
                    if (message.sessionId != currentSessionId) return
                    handleIncomingChatPacketLocked(message)
                    publishStateLocked()
                }
            }

            is ChatTyping -> {
                synchronized(lock) {
                    if (message.sessionId != currentSessionId) return
                    if (message.senderId == selfParticipantId) return
                    val now = System.currentTimeMillis()
                    if (message.scope == TogetherChatScope.DM) {
                        if (message.isTyping) dmTypingPeers[message.senderId] = now else dmTypingPeers.remove(message.senderId)
                    } else {
                        if (message.isTyping) roomTypingPeers[message.senderId] = now else roomTypingPeers.remove(message.senderId)
                    }
                    publishStateLocked()
                }
            }

            else -> Unit
        }
    }

    fun sendTextMessage(
        threadId: String,
        text: String,
        replyTo: TogetherChatMessageItem? = null,
        sharedTrack: TogetherTrack? = null,
    ): Boolean {
        val cleanText = text.trim()
        if (cleanText.isBlank() && sharedTrack == null) return false

        val packet: ChatPacket
        val localItem: TogetherChatMessageItem
        val sendFn: ((TogetherMessage) -> Unit)?

        synchronized(lock) {
            if (currentSessionId.isBlank() || selfParticipantId.isBlank()) return false
            val isDm = threadId.startsWith("dm:")
            val scope = if (isDm) TogetherChatScope.DM else TogetherChatScope.ROOM
            val recipientId = if (isDm) threadId.removePrefix("dm:") else null

            val key: SecretKey
            val keyVer: Int
            if (isDm) {
                val peerId = recipientId ?: return false
                key = dmKeys[peerId] ?: return false
                keyVer = 1
            } else {
                keyVer = currentRoomKeyVersion
                key = roomKeys[keyVer] ?: return false
            }

            val messageId = UUID.randomUUID().toString()
            val sentAtMs = System.currentTimeMillis()
            val replyPreview =
                replyTo?.let {
                    it.text.ifBlank { it.sharedTrack?.title.orEmpty() }.take(80)
                }

            val payload =
                TogetherChatPlaintextPayload(
                    messageId = messageId,
                    kind = "text",
                    text = cleanText,
                    replyToMessageId = replyTo?.messageId,
                    replyToSenderName = replyTo?.senderName,
                    replyToPreview = replyPreview,
                    sharedTrack = sharedTrack,
                )

            val (iv, ciphertext) =
                TogetherCrypto.encryptPayload(
                    key = key,
                    payload = payload,
                    sessionId = currentSessionId,
                    senderId = selfParticipantId,
                    scope = scope,
                    recipientId = recipientId,
                    keyVersion = keyVer,
                )

            packet =
                ChatPacket(
                    sessionId = currentSessionId,
                    senderId = selfParticipantId,
                    recipientId = recipientId,
                    scope = scope,
                    keyVersion = keyVer,
                    iv = iv,
                    ciphertext = ciphertext,
                    sentAtMs = sentAtMs,
                )

            localItem =
                TogetherChatMessageItem(
                    messageId = messageId,
                    threadId = threadId,
                    senderId = selfParticipantId,
                    senderName = selfDisplayName,
                    text = cleanText,
                    sentAtMs = sentAtMs,
                    isFromMe = true,
                    replyToMessageId = replyTo?.messageId,
                    replyToSenderName = replyTo?.senderName,
                    replyToPreview = replyPreview,
                    sharedTrack = sharedTrack,
                )

            appendMessageLocked(threadId, localItem)
            sendFn = transportSend
            publishStateLocked()
        }

        sendFn?.invoke(packet)
        return true
    }

    fun sendReaction(
        threadId: String,
        targetMessageId: String,
        emoji: String,
    ): Boolean {
        val packet: ChatPacket
        val sendFn: ((TogetherMessage) -> Unit)?

        synchronized(lock) {
            if (currentSessionId.isBlank() || selfParticipantId.isBlank()) return false
            val isDm = threadId.startsWith("dm:")
            val scope = if (isDm) TogetherChatScope.DM else TogetherChatScope.ROOM
            val recipientId = if (isDm) threadId.removePrefix("dm:") else null

            val key: SecretKey
            val keyVer: Int
            if (isDm) {
                val peerId = recipientId ?: return false
                key = dmKeys[peerId] ?: return false
                keyVer = 1
            } else {
                keyVer = currentRoomKeyVersion
                key = roomKeys[keyVer] ?: return false
            }

            val payload =
                TogetherChatPlaintextPayload(
                    messageId = UUID.randomUUID().toString(),
                    kind = "reaction",
                    reactionEmoji = emoji,
                    reactionTargetMessageId = targetMessageId,
                )

            val (iv, ciphertext) =
                TogetherCrypto.encryptPayload(
                    key = key,
                    payload = payload,
                    sessionId = currentSessionId,
                    senderId = selfParticipantId,
                    scope = scope,
                    recipientId = recipientId,
                    keyVersion = keyVer,
                )

            packet =
                ChatPacket(
                    sessionId = currentSessionId,
                    senderId = selfParticipantId,
                    recipientId = recipientId,
                    scope = scope,
                    keyVersion = keyVer,
                    iv = iv,
                    ciphertext = ciphertext,
                    sentAtMs = System.currentTimeMillis(),
                )

            toggleReactionLocked(
                threadId = threadId,
                targetMessageId = targetMessageId,
                reactorId = selfParticipantId,
                emoji = emoji,
            )
            sendFn = transportSend
            publishStateLocked()
        }

        sendFn?.invoke(packet)
        return true
    }

    fun sendTyping(
        threadId: String,
        isTyping: Boolean,
    ) {
        val packet: ChatTyping
        val sendFn: ((TogetherMessage) -> Unit)?
        synchronized(lock) {
            if (currentSessionId.isBlank() || selfParticipantId.isBlank()) return
            val isDm = threadId.startsWith("dm:")
            val scope = if (isDm) TogetherChatScope.DM else TogetherChatScope.ROOM
            val recipientId = if (isDm) threadId.removePrefix("dm:") else null
            packet =
                ChatTyping(
                    sessionId = currentSessionId,
                    senderId = selfParticipantId,
                    recipientId = recipientId,
                    scope = scope,
                    isTyping = isTyping,
                )
            sendFn = transportSend
        }
        sendFn?.invoke(packet)
    }

    private fun registerPeerKeyLocked(entry: TogetherChatParticipantKey) {
        if (entry.participantId == selfParticipantId) return
        val pub = entry.e2eePublicKey.trim()
        if (pub.isBlank()) return

        val existing = peerEntries[entry.participantId]
        val derivedKey = deriveDmKeyLocked(entry.participantId, pub)
        if (derivedKey != null) {
            dmKeys[entry.participantId] = derivedKey
        }
        val safetyCode = computeSafetyCodeLocked(pub)

        peerEntries[entry.participantId] =
            TogetherChatPeer(
                participantId = entry.participantId,
                displayName = entry.displayName.ifBlank { existing?.displayName ?: "Guest" },
                isHost = entry.isHost,
                e2eePublicKey = pub,
                e2eeReady = derivedKey != null,
                safetyCode = safetyCode,
                unreadCount = existing?.unreadCount ?: 0,
                isTypingInDm = existing?.isTypingInDm ?: false,
                lastMessagePreview = existing?.lastMessagePreview,
                lastMessageAtMs = existing?.lastMessageAtMs,
            )

        if (isHostRole && derivedKey != null) {
            shareRoomKeyWithPeerLocked(entry.participantId, derivedKey)
        }
    }

    private fun deriveDmKeyLocked(
        peerParticipantId: String,
        peerPublicKey: String,
    ): SecretKey? {
        val id = identity ?: return null
        if (selfParticipantId.isBlank()) return null
        return runCatching {
            TogetherCrypto.deriveDmKey(
                myPrivateKey = id.keyPair.private,
                peerPublicKeyBase64 = peerPublicKey,
                sessionId = currentSessionId,
                participantA = selfParticipantId,
                participantB = peerParticipantId,
            )
        }.getOrNull()
    }

    private fun computeSafetyCodeLocked(peerPublicKey: String): String? {
        val myPub = identity?.publicKeyBase64 ?: return null
        return runCatching {
            TogetherCrypto.computeDmSafetyCode(
                myPublicKeyBase64 = myPub,
                peerPublicKeyBase64 = peerPublicKey,
                sessionId = currentSessionId,
            )
        }.getOrNull()
    }

    private fun shareRoomKeyWithPeerLocked(
        peerParticipantId: String,
        dmKey: SecretKey,
    ) {
        if (selfParticipantId.isBlank()) return
        if (roomKeySharedTo[peerParticipantId] == currentRoomKeyVersion) return
        val roomKey = roomKeys[currentRoomKeyVersion] ?: return
        val sendFn = transportSend ?: return

        val (iv, ciphertext) =
            TogetherCrypto.wrapRoomKey(
                dmKey = dmKey,
                roomKey = roomKey,
                sessionId = currentSessionId,
                senderId = selfParticipantId,
                recipientId = peerParticipantId,
                keyVersion = currentRoomKeyVersion,
            )
        roomKeySharedTo[peerParticipantId] = currentRoomKeyVersion
        val msg =
            ChatRoomKeyShare(
                sessionId = currentSessionId,
                senderId = selfParticipantId,
                recipientId = peerParticipantId,
                keyVersion = currentRoomKeyVersion,
                iv = iv,
                ciphertext = ciphertext,
            )
        scope.launch { sendFn(msg) }
    }

    private fun shareCurrentRoomKeyWithAllPeersLocked() {
        peerEntries.keys.forEach { peerId ->
            val dmKey = dmKeys[peerId] ?: return@forEach
            shareRoomKeyWithPeerLocked(peerId, dmKey)
        }
    }

    private fun rotateRoomKeyLocked() {
        if (!isHostRole) return
        val nextVersion = currentRoomKeyVersion + 1
        currentRoomKeyVersion = nextVersion
        roomKeys[nextVersion] = TogetherCrypto.generateRoomAesKey()
        roomKeySharedTo.clear()
        shareCurrentRoomKeyWithAllPeersLocked()
    }

    private fun flushPendingRoomKeySharesLocked() {
        if (pendingKeyShares.isEmpty() || selfParticipantId.isBlank()) return
        val iterator = pendingKeyShares.iterator()
        while (iterator.hasNext()) {
            val share = iterator.next()
            if (unwrapAndStoreRoomKeyLocked(share)) {
                iterator.remove()
            }
        }
    }

    private fun unwrapAndStoreRoomKeyLocked(share: ChatRoomKeyShare): Boolean {
        val dmKey = dmKeys[share.senderId] ?: return false
        val unwrapped =
            runCatching {
                TogetherCrypto.unwrapRoomKey(
                    dmKey = dmKey,
                    ivBase64 = share.iv,
                    ciphertextBase64 = share.ciphertext,
                    sessionId = currentSessionId,
                    senderId = share.senderId,
                    recipientId = selfParticipantId,
                    keyVersion = share.keyVersion,
                )
            }.getOrNull() ?: return false

        roomKeys[share.keyVersion] = unwrapped
        if (share.keyVersion >= currentRoomKeyVersion) {
            currentRoomKeyVersion = share.keyVersion
        }
        return true
    }

    private fun handleIncomingChatPacketLocked(packet: ChatPacket) {
        if (packet.senderId == selfParticipantId) return

        val key =
            if (packet.scope == TogetherChatScope.DM) {
                dmKeys[packet.senderId]
            } else {
                roomKeys[packet.keyVersion]
            } ?: return

        val payload =
            runCatching {
                TogetherCrypto.decryptPayload(
                    key = key,
                    ivBase64 = packet.iv,
                    ciphertextBase64 = packet.ciphertext,
                    sessionId = currentSessionId,
                    senderId = packet.senderId,
                    scope = packet.scope,
                    recipientId = packet.recipientId,
                    keyVersion = packet.keyVersion,
                )
            }.getOrNull() ?: return

        val threadId =
            if (packet.scope == TogetherChatScope.DM) {
                TogetherChatState.dmThreadId(packet.senderId)
            } else {
                TogetherChatState.RoomThreadId
            }

        if (packet.scope == TogetherChatScope.DM) {
            dmTypingPeers.remove(packet.senderId)
        } else {
            roomTypingPeers.remove(packet.senderId)
        }

        if (payload.kind == "reaction") {
            val targetId = payload.reactionTargetMessageId ?: return
            val emoji = payload.reactionEmoji ?: return
            toggleReactionLocked(
                threadId = threadId,
                targetMessageId = targetId,
                reactorId = packet.senderId,
                emoji = emoji,
            )
            return
        }

        val senderName = peerEntries[packet.senderId]?.displayName ?: "Friend"
        val item =
            TogetherChatMessageItem(
                messageId = payload.messageId,
                threadId = threadId,
                senderId = packet.senderId,
                senderName = senderName,
                text = payload.text,
                sentAtMs = packet.sentAtMs,
                isFromMe = false,
                replyToMessageId = payload.replyToMessageId,
                replyToSenderName = payload.replyToSenderName,
                replyToPreview = payload.replyToPreview,
                sharedTrack = payload.sharedTrack,
            )
        appendMessageLocked(threadId, item)

        if (openThreadId != threadId) {
            unreadCounts[threadId] = (unreadCounts[threadId] ?: 0) + 1
        }
    }

    private fun appendMessageLocked(
        threadId: String,
        item: TogetherChatMessageItem,
    ) {
        val existing = threadsMap[threadId].orEmpty()
        if (existing.any { it.messageId == item.messageId }) return
        threadsMap[threadId] = (existing + item).takeLast(250)
    }

    private fun toggleReactionLocked(
        threadId: String,
        targetMessageId: String,
        reactorId: String,
        emoji: String,
    ) {
        val list = threadsMap[threadId] ?: return
        threadsMap[threadId] =
            list.map { msg ->
                if (msg.messageId != targetMessageId) {
                    msg
                } else {
                    val updated = msg.reactions.toMutableMap()
                    val currentReactors = updated[emoji].orEmpty()
                    val nextReactors =
                        if (reactorId in currentReactors) {
                            currentReactors - reactorId
                        } else {
                            currentReactors + reactorId
                        }
                    if (nextReactors.isEmpty()) {
                        updated.remove(emoji)
                    } else {
                        updated[emoji] = nextReactors
                    }
                    msg.copy(reactions = updated)
                }
            }
    }

    private fun startTypingExpiryLoop() {
        typingCleanupJob?.cancel()
        typingCleanupJob =
            scope.launch {
                while (true) {
                    delay(2000)
                    val now = System.currentTimeMillis()
                    synchronized(lock) {
                        var changed = false
                        roomTypingPeers.entries.removeIf { (_, ts) ->
                            val expired = now - ts > 5000L
                            if (expired) changed = true
                            expired
                        }
                        dmTypingPeers.entries.removeIf { (_, ts) ->
                            val expired = now - ts > 5000L
                            if (expired) changed = true
                            expired
                        }
                        if (changed) publishStateLocked()
                    }
                }
            }
    }

    private fun clearInternal() {
        identity = null
        transportSend = null
        currentSessionId = ""
        selfParticipantId = ""
        selfDisplayName = ""
        isHostRole = false
        roomKeys.clear()
        currentRoomKeyVersion = 1
        roomKeySharedTo.clear()
        dmKeys.clear()
        peerEntries.clear()
        threadsMap.clear()
        unreadCounts.clear()
        roomTypingPeers.clear()
        dmTypingPeers.clear()
        pendingKeyShares.clear()
        openThreadId = null
    }

    private fun publishStateLocked() {
        val roomKey = roomKeys[currentRoomKeyVersion]
        val roomSafety =
            roomKey?.let {
                runCatching { TogetherCrypto.computeRoomSafetyCode(it, currentSessionId) }.getOrNull()
            }
        val roomMsgs = threadsMap[TogetherChatState.RoomThreadId].orEmpty()
        val lastRoom = roomMsgs.lastOrNull()
        val roomPreview =
            lastRoom?.let { msg ->
                val body = msg.text.ifBlank { msg.sharedTrack?.title?.let { "🎵 $it" }.orEmpty() }
                if (msg.isFromMe) "You: $body" else "${msg.senderName}: $body"
            }

        val peerList =
            peerEntries.values
                .sortedWith(compareByDescending<TogetherChatPeer> { it.isHost }.thenBy { it.displayName.lowercase() })
                .map { peer ->
                    val dmId = TogetherChatState.dmThreadId(peer.participantId)
                    val lastDm = threadsMap[dmId]?.lastOrNull()
                    val preview =
                        lastDm?.let { msg ->
                            val body = msg.text.ifBlank { msg.sharedTrack?.title?.let { "🎵 $it" }.orEmpty() }
                            if (msg.isFromMe) "You: $body" else body
                        }
                    peer.copy(
                        unreadCount = unreadCounts[dmId] ?: 0,
                        isTypingInDm = dmTypingPeers.containsKey(peer.participantId),
                        lastMessagePreview = preview,
                        lastMessageAtMs = lastDm?.sentAtMs,
                    )
                }

        val typingNames =
            roomTypingPeers.keys.mapNotNull { pid -> peerEntries[pid]?.displayName }

        _state.value =
            TogetherChatState(
                active = currentSessionId.isNotBlank(),
                sessionId = currentSessionId,
                selfParticipantId = selfParticipantId,
                selfDisplayName = selfDisplayName,
                isHost = isHostRole,
                roomEncryptedReady = roomKey != null,
                roomSafetyCode = roomSafety,
                roomUnreadCount = unreadCounts[TogetherChatState.RoomThreadId] ?: 0,
                roomLastMessagePreview = roomPreview,
                roomLastMessageAtMs = lastRoom?.sentAtMs,
                roomTypingPeerNames = typingNames,
                peers = peerList,
                threads = threadsMap.toMap(),
                activeOpenThreadId = openThreadId,
            )
    }
}
