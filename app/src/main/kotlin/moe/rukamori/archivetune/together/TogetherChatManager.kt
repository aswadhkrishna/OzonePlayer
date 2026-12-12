/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.TogetherChatBubbleStyleKey
import moe.rukamori.archivetune.constants.TogetherChatIdentitySecretKey
import moe.rukamori.archivetune.constants.TogetherChatInboxTokenKey
import moe.rukamori.archivetune.constants.TogetherChatSaveHistoryKey
import moe.rukamori.archivetune.constants.TogetherChatShowTypingKey
import moe.rukamori.archivetune.constants.TogetherChatSoundAlertsKey
import moe.rukamori.archivetune.constants.TogetherChatWallpaperBlurKey
import moe.rukamori.archivetune.constants.TogetherChatWallpaperDimKey
import moe.rukamori.archivetune.constants.TogetherChatWallpaperTypeKey
import moe.rukamori.archivetune.constants.TogetherChatWallpaperValueKey
import moe.rukamori.archivetune.constants.TogetherClientIdKey
import moe.rukamori.archivetune.constants.TogetherDisplayNameKey
import moe.rukamori.archivetune.together.db.TogetherChatContactEntity
import moe.rukamori.archivetune.together.db.TogetherChatDao
import moe.rukamori.archivetune.together.db.TogetherChatMessageEntity
import moe.rukamori.archivetune.together.db.TogetherChatRelation
import moe.rukamori.archivetune.together.db.TogetherChatThreadEntity
import moe.rukamori.archivetune.utils.dataStore
import timber.log.Timber
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

internal const val TOGETHER_KEY_CHANGED_PREFIX = "⚠️ Key changed"

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TogetherChatEntryPoint {
    fun togetherChatManager(): TogetherChatManager
}

enum class TogetherChatWallpaperType(val key: String) {
    NONE("NONE"),
    PRESET("PRESET"),
    CUSTOM("CUSTOM"),
    ;

    companion object {
        fun fromKey(value: String?): TogetherChatWallpaperType =
            entries.firstOrNull { it.key.equals(value?.trim(), ignoreCase = true) } ?: NONE
    }
}

enum class TogetherChatBubbleStyle(val key: String) {
    AURORA("AURORA"),
    TELEGRAM("TELEGRAM"),
    MINIMAL("MINIMAL"),
    ;

    companion object {
        fun fromKey(value: String?): TogetherChatBubbleStyle =
            entries.firstOrNull { it.key.equals(value?.trim(), ignoreCase = true) } ?: AURORA
    }
}

@Immutable
data class TogetherChatSettingsState(
    val wallpaperType: TogetherChatWallpaperType = TogetherChatWallpaperType.NONE,
    val wallpaperValue: String = "",
    val wallpaperDim: Float = 0.35f,
    val wallpaperBlur: Float = 0f,
    val saveHistory: Boolean = true,
    val showTypingIndicators: Boolean = true,
    val bubbleStyle: TogetherChatBubbleStyle = TogetherChatBubbleStyle.AURORA,
    val soundAlerts: Boolean = true,
)

@Immutable
data class TogetherChatPeer(
    val participantId: String,
    val peerKey: String,
    val displayName: String,
    val customNickname: String? = null,
    val relation: TogetherChatRelation = TogetherChatRelation.NONE,
    val customRelationLabel: String? = null,
    val priorityRank: Int = 0,
    val isPinned: Boolean = false,
    val isHost: Boolean = false,
    val isOnlineInSession: Boolean = false,
    val e2eePublicKey: String = "",
    val e2eeReady: Boolean = false,
    val canSendOffline: Boolean = false,
    val safetyCode: String? = null,
    val unreadCount: Int = 0,
    val isTypingInDm: Boolean = false,
    val lastSenderName: String? = null,
    val lastSenderIsMe: Boolean = false,
    val lastMessagePreview: String? = null,
    val lastMessageAtMs: Long? = null,
    val customWallpaperPath: String? = null,
) {
    val effectiveName: String
        get() = customNickname?.trim()?.takeIf { it.isNotBlank() } ?: displayName

    val effectivePriorityScore: Int
        get() = if (priorityRank > 0) priorityRank else relation.defaultPriority

    val relationBadgeLabel: String?
        get() =
            when {
                relation == TogetherChatRelation.CUSTOM && !customRelationLabel.isNullOrBlank() ->
                    "${relation.emoji} ${customRelationLabel.trim()}"
                relation != TogetherChatRelation.NONE ->
                    "${relation.emoji} ${relation.storageKey.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }}"
                else -> null
            }
}

@Immutable
data class TogetherChatMessageItem(
    val messageId: String,
    val threadId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val sentAtMs: Long,
    val isFromMe: Boolean,
    val kind: String = "text",
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToPreview: String? = null,
    val sharedTrack: TogetherTrack? = null,
    val invitePayload: TogetherChatInvitePayload? = null,
    val reactions: Map<String, List<String>> = emptyMap(),
)

@Immutable
data class TogetherChatState(
    val active: Boolean = false,
    val sessionId: String = "",
    val selfParticipantId: String = "",
    val selfPeerKey: String = "",
    val selfDisplayName: String = "",
    val isHost: Boolean = false,
    val roomEncryptedReady: Boolean = false,
    val roomSafetyCode: String? = null,
    val roomUnreadCount: Int = 0,
    val roomLastSenderName: String? = null,
    val roomLastSenderIsMe: Boolean = false,
    val roomLastMessagePreview: String? = null,
    val roomLastMessageAtMs: Long? = null,
    val roomCustomWallpaperPath: String? = null,
    val roomTypingPeerNames: List<String> = emptyList(),
    val peers: List<TogetherChatPeer> = emptyList(),
    val threads: Map<String, List<TogetherChatMessageItem>> = emptyMap(),
    val activeOpenThreadId: String? = null,
    val settings: TogetherChatSettingsState = TogetherChatSettingsState(),
    val historyLoaded: Boolean = false,
) {
    val totalUnreadCount: Int
        get() = roomUnreadCount + peers.sumOf { it.unreadCount }

    companion object {
        const val RoomThreadId = "room"

        fun dmThreadId(peerKey: String): String = "dm:$peerKey"
    }
}

@Singleton
class TogetherChatManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val chatDao: TogetherChatDao,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _state = MutableStateFlow(TogetherChatState())
        val state: StateFlow<TogetherChatState> = _state.asStateFlow()

        private val lock = Any()
        private val inboxTokenMutex = Mutex()
        private var identity: TogetherE2eeIdentity? = null
        private var selfClientId: String = ""
        private var selfPeerKey: String = ""
        private var inboxToken: String = ""
        @Volatile private var inboxClaimed: Boolean = false
        @Volatile private var inboxPollStoppedForSession: Boolean = false
        private var transportSend: ((TogetherMessage) -> Unit)? = null
        private var currentSessionId: String = ""
        private var selfParticipantId: String = ""
        private var selfDisplayName: String = ""
        private var isHostRole: Boolean = false
        private var settingsState: TogetherChatSettingsState = TogetherChatSettingsState()
        private var historyLoaded: Boolean = false

        // Session ephemeral crypto/presence maps
        private val roomKeys = ConcurrentHashMap<Int, SecretKey>()
        private var currentRoomKeyVersion: Int = 1
        private val roomKeySharedTo = ConcurrentHashMap<String, Int>() // participantId -> version
        private val dmKeys = ConcurrentHashMap<String, SecretKey>() // participantId -> SecretKey
        private val participantToPeerKey = ConcurrentHashMap<String, String>() // participantId -> peerKey
        private val peerKeyToParticipant = ConcurrentHashMap<String, String>() // peerKey -> participantId
        private val onlinePeerKeys = ConcurrentHashMap.newKeySet<String>()
        private val roomTypingPeers = ConcurrentHashMap<String, Long>()
        private val dmTypingPeers = ConcurrentHashMap<String, Long>()
        private val pendingKeyShares = mutableListOf<ChatRoomKeyShare>()

        // Persisted in-memory mirror maps (keyed by peerKey / threadId)
        private val contactEntries = ConcurrentHashMap<String, TogetherChatContactEntity>()
        private val threadMetaMap = ConcurrentHashMap<String, TogetherChatThreadEntity>()
        private val threadsMap = ConcurrentHashMap<String, List<TogetherChatMessageItem>>()
        private val unreadCounts = ConcurrentHashMap<String, Int>()
        private val livePeerSnapshots = ConcurrentHashMap<String, LivePeerInfo>()

        private data class LivePeerInfo(
            val participantId: String,
            val peerKey: String,
            val displayName: String,
            val isHost: Boolean,
            val e2eePublicKey: String,
            val e2eeReady: Boolean,
            val safetyCode: String?,
        )

        private var typingCleanupJob: Job? = null
        private var inboxPollJob: Job? = null
        private var openThreadId: String? = null
        private var lastInboxSeq: Long = 0L

        private val reactionsSerializer =
            MapSerializer(String.serializer(), ListSerializer(String.serializer()))

        init {
            scope.launch {
                loadPersistentIdentityAndSettings()
                loadPersistedHistory()
                claimInboxIfNeeded()
                syncInboxNow()
            }
            scope.launch {
                observeSettingsChanges()
            }
        }

        private fun generateInboxToken(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        private suspend fun getOrCreateInboxToken(): String =
            inboxTokenMutex.withLock {
                synchronized(lock) {
                    if (inboxToken.isNotBlank()) return@withLock inboxToken
                }
                val prefs = runCatching { context.dataStore.data.first() }.getOrNull()
                var token = prefs?.get(TogetherChatInboxTokenKey)?.trim().orEmpty()
                if (token.isBlank()) {
                    token = generateInboxToken()
                    runCatching {
                        context.dataStore.edit { it[TogetherChatInboxTokenKey] = token }
                    }
                }
                synchronized(lock) {
                    inboxToken = token
                }
                token
            }

        private suspend fun loadPersistentIdentityAndSettings() {
            val prefs = runCatching { context.dataStore.data.first() }.getOrNull()
            var clientId = prefs?.get(TogetherClientIdKey)?.trim().orEmpty()
            if (clientId.isBlank()) {
                clientId = UUID.randomUUID().toString()
                runCatching {
                    context.dataStore.edit { it[TogetherClientIdKey] = clientId }
                }
            }
            val derivedPeerKey = TogetherCrypto.derivePeerKey(clientId)
            val savedIdentity = TogetherCrypto.deserializeIdentity(prefs?.get(TogetherChatIdentitySecretKey))
            val resolvedIdentity =
                savedIdentity ?: TogetherCrypto.generateIdentityKeyPair().also { fresh ->
                    runCatching {
                        context.dataStore.edit {
                            it[TogetherChatIdentitySecretKey] = TogetherCrypto.serializeIdentity(fresh)
                        }
                    }
                }
            val savedDisplayName =
                prefs?.get(TogetherDisplayNameKey)?.trim()?.takeIf { it.isNotBlank() }
                    ?: Build.MODEL?.takeIf { it.isNotBlank() }
                    ?: "Ozone User"

            val loadedSettings =
                TogetherChatSettingsState(
                    wallpaperType = TogetherChatWallpaperType.fromKey(prefs?.get(TogetherChatWallpaperTypeKey)),
                    wallpaperValue = prefs?.get(TogetherChatWallpaperValueKey).orEmpty(),
                    wallpaperDim = (prefs?.get(TogetherChatWallpaperDimKey) ?: 0.35f).coerceIn(0f, 0.85f),
                    wallpaperBlur = (prefs?.get(TogetherChatWallpaperBlurKey) ?: 0f).coerceIn(0f, 30f),
                    saveHistory = prefs?.get(TogetherChatSaveHistoryKey) ?: true,
                    showTypingIndicators = prefs?.get(TogetherChatShowTypingKey) ?: true,
                    bubbleStyle = TogetherChatBubbleStyle.fromKey(prefs?.get(TogetherChatBubbleStyleKey)),
                    soundAlerts = prefs?.get(TogetherChatSoundAlertsKey) ?: true,
                )

            synchronized(lock) {
                identity = resolvedIdentity
                selfClientId = clientId
                selfPeerKey = derivedPeerKey
                if (selfDisplayName.isBlank()) selfDisplayName = savedDisplayName
                settingsState = loadedSettings
                publishStateLocked()
            }
            getOrCreateInboxToken()
        }

        private suspend fun observeSettingsChanges() {
            // Observe settings changes live
            context.dataStore.data.collect { p ->
                val next =
                    TogetherChatSettingsState(
                        wallpaperType = TogetherChatWallpaperType.fromKey(p[TogetherChatWallpaperTypeKey]),
                        wallpaperValue = p[TogetherChatWallpaperValueKey].orEmpty(),
                        wallpaperDim = (p[TogetherChatWallpaperDimKey] ?: 0.35f).coerceIn(0f, 0.85f),
                        wallpaperBlur = (p[TogetherChatWallpaperBlurKey] ?: 0f).coerceIn(0f, 30f),
                        saveHistory = p[TogetherChatSaveHistoryKey] ?: true,
                        showTypingIndicators = p[TogetherChatShowTypingKey] ?: true,
                        bubbleStyle = TogetherChatBubbleStyle.fromKey(p[TogetherChatBubbleStyleKey]),
                        soundAlerts = p[TogetherChatSoundAlertsKey] ?: true,
                    )
                val nextName = p[TogetherDisplayNameKey]?.trim()?.takeIf { it.isNotBlank() }
                synchronized(lock) {
                    settingsState = next
                    if (nextName != null && currentSessionId.isBlank()) {
                        selfDisplayName = nextName
                    }
                    publishStateLocked()
                }
            }
        }

        private suspend fun loadPersistedHistory() {
            val contacts = runCatching { chatDao.getAllContacts() }.getOrElse { emptyList() }
            val threads = runCatching { chatDao.getAllThreads() }.getOrElse { emptyList() }
            val messages = runCatching { chatDao.getAllMessages() }.getOrElse { emptyList() }

            synchronized(lock) {
                contacts.forEach { contactEntries[it.peerKey] = it }
                threads.forEach { thread ->
                    threadMetaMap[thread.threadId] = thread
                    if (thread.unreadCount > 0) {
                        unreadCounts[thread.threadId] = thread.unreadCount
                    }
                }
                messages.groupBy { it.threadId }.forEach { (threadId, list) ->
                    val existing = threadsMap[threadId].orEmpty()
                    val merged =
                        (existing + list.map { it.toModel() })
                            .distinctBy { it.messageId }
                            .sortedBy { it.sentAtMs }
                            .takeLast(500)
                    threadsMap[threadId] = merged
                }
                historyLoaded = true
                publishStateLocked()
            }
        }

        private fun ensureIdentitySync(): TogetherE2eeIdentity {
            identity?.let { return it }
            val prefs = kotlinx.coroutines.runBlocking { runCatching { context.dataStore.data.first() }.getOrNull() }
            var clientId = prefs?.get(TogetherClientIdKey)?.trim().orEmpty()
            if (clientId.isBlank()) {
                clientId = UUID.randomUUID().toString()
                scope.launch {
                    runCatching { context.dataStore.edit { it[TogetherClientIdKey] = clientId } }
                }
            }
            val derivedPeer = TogetherCrypto.derivePeerKey(clientId)
            val saved = TogetherCrypto.deserializeIdentity(prefs?.get(TogetherChatIdentitySecretKey))
            val resolved =
                saved ?: TogetherCrypto.generateIdentityKeyPair().also { fresh ->
                    scope.launch {
                        runCatching {
                            context.dataStore.edit {
                                it[TogetherChatIdentitySecretKey] = TogetherCrypto.serializeIdentity(fresh)
                            }
                        }
                    }
                }
            identity = resolved
            selfClientId = clientId
            selfPeerKey = derivedPeer
            return resolved
        }

        fun startSession(
            sessionId: String,
            isHost: Boolean,
            selfDisplayName: String,
            selfParticipantId: String? = null,
            transportSend: (TogetherMessage) -> Unit,
        ): String {
            val persistentId = ensureIdentitySync()
            synchronized(lock) {
                clearSessionOnlyLocked()
                this.identity = persistentId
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
            return persistentId.publicKeyBase64
        }

        fun updateSelfDisplayName(displayName: String) {
            val clean = displayName.trim()
            if (clean.isBlank()) return
            synchronized(lock) {
                selfDisplayName = clean
                publishStateLocked()
            }
        }

        fun stopSession() {
            typingCleanupJob?.cancel()
            typingCleanupJob = null
            synchronized(lock) {
                clearSessionOnlyLocked()
                publishStateLocked()
            }
        }

        fun setOpenThread(threadId: String?) {
            synchronized(lock) {
                openThreadId = threadId
                if (threadId != null) {
                    unreadCounts.remove(threadId)
                    threadMetaMap[threadId]?.let { existing ->
                        threadMetaMap[threadId] = existing.copy(unreadCount = 0)
                    }
                    scope.launch {
                        runCatching { chatDao.clearThreadUnread(threadId) }
                    }
                }
                publishStateLocked()
            }
            if (threadId != null) {
                startInboxPollingLoop()
            }
        }

        fun setInboxPollingActive(active: Boolean) {
            if (active) {
                startInboxPollingLoop()
            } else {
                inboxPollJob?.cancel()
                inboxPollJob = null
            }
        }

        fun resolvePeerThreadId(
            participantId: String,
            isHostParticipant: Boolean,
        ): String? {
            synchronized(lock) {
                if (isHostParticipant) {
                    val hostPeer = livePeerSnapshots.values.firstOrNull { it.isHost } ?: return null
                    return TogetherChatState.dmThreadId(hostPeer.peerKey)
                }
                if (participantId == selfParticipantId) return null
                val peerKey = participantToPeerKey[participantId]
                if (peerKey != null) {
                    return TogetherChatState.dmThreadId(peerKey)
                }
                return null
            }
        }

        fun onParticipantLeft(participantId: String) {
            synchronized(lock) {
                if (currentSessionId.isBlank()) return
                val peerKey = participantToPeerKey.remove(participantId)
                if (peerKey != null) {
                    peerKeyToParticipant.remove(peerKey)
                    onlinePeerKeys.remove(peerKey)
                    livePeerSnapshots.remove(peerKey)
                }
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
                    var announceMessage: ChatKeyAnnounce? = null
                    synchronized(lock) {
                        if (message.sessionId != currentSessionId) return
                        selfParticipantId = message.participantId
                        val pubKey = identity?.publicKeyBase64
                        if (!pubKey.isNullOrBlank() && selfParticipantId.isNotBlank()) {
                            announceMessage =
                                ChatKeyAnnounce(
                                    sessionId = currentSessionId,
                                    participantId = selfParticipantId,
                                    displayName = selfDisplayName,
                                    isHost = isHostRole,
                                    e2eePublicKey = pubKey,
                                    peerKey = selfPeerKey,
                                )
                        }
                        livePeerSnapshots.values.forEach { peer ->
                            deriveDmKeyLocked(peer.participantId, peer.e2eePublicKey)?.let { key ->
                                dmKeys[peer.participantId] = key
                                livePeerSnapshots[peer.peerKey] =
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
                    announceMessage?.let { transportSend?.invoke(it) }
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
                                peerKey = message.peerKey,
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

            val messageId = UUID.randomUUID().toString()
            val sentAtMs = System.currentTimeMillis()
            val replyPreview =
                replyTo?.let {
                    it.text.ifBlank { it.sharedTrack?.title ?: it.invitePayload?.hostName.orEmpty() }.take(80)
                }

            var packet: ChatPacket? = null
            var sendFn: ((TogetherMessage) -> Unit)? = null
            var offlineRecipientPeerKey: String? = null
            var offlineRecipientPubKey: String? = null
            var payloadToSend: TogetherChatPlaintextPayload? = null

            synchronized(lock) {
                val isDm = threadId.startsWith("dm:")
                val peerKey = if (isDm) threadId.removePrefix("dm:") else null
                val mySenderName = selfDisplayName.ifBlank { "You" }
                val myIdForBubble = selfParticipantId.ifBlank { selfPeerKey.ifBlank { "me" } }

                val payload =
                    TogetherChatPlaintextPayload(
                        messageId = messageId,
                        kind = "text",
                        text = cleanText,
                        senderPeerKey = selfPeerKey,
                        replyToMessageId = replyTo?.messageId,
                        replyToSenderName = replyTo?.senderName,
                        replyToPreview = replyPreview,
                        sharedTrack = sharedTrack,
                    )
                payloadToSend = payload

                val canSendLiveSession =
                    if (currentSessionId.isNotBlank() && selfParticipantId.isNotBlank()) {
                        if (isDm) {
                            val participantId = peerKey?.let { peerKeyToParticipant[it] }
                            val dmKey = participantId?.let { dmKeys[it] }
                            if (participantId != null && dmKey != null) {
                                val (iv, ciphertext) =
                                    TogetherCrypto.encryptPayload(
                                        key = dmKey,
                                        payload = payload,
                                        sessionId = currentSessionId,
                                        senderId = selfParticipantId,
                                        scope = TogetherChatScope.DM,
                                        recipientId = participantId,
                                        keyVersion = 1,
                                    )
                                packet =
                                    ChatPacket(
                                        sessionId = currentSessionId,
                                        senderId = selfParticipantId,
                                        recipientId = participantId,
                                        scope = TogetherChatScope.DM,
                                        keyVersion = 1,
                                        iv = iv,
                                        ciphertext = ciphertext,
                                        sentAtMs = sentAtMs,
                                    )
                                sendFn = transportSend
                                true
                            } else {
                                false
                            }
                        } else {
                            val keyVer = currentRoomKeyVersion
                            val roomKey = roomKeys[keyVer] ?: return false
                            val (iv, ciphertext) =
                                TogetherCrypto.encryptPayload(
                                    key = roomKey,
                                    payload = payload,
                                    sessionId = currentSessionId,
                                    senderId = selfParticipantId,
                                    scope = TogetherChatScope.ROOM,
                                    recipientId = null,
                                    keyVersion = keyVer,
                                )
                            packet =
                                ChatPacket(
                                    sessionId = currentSessionId,
                                    senderId = selfParticipantId,
                                    recipientId = null,
                                    scope = TogetherChatScope.ROOM,
                                    keyVersion = keyVer,
                                    iv = iv,
                                    ciphertext = ciphertext,
                                    sentAtMs = sentAtMs,
                                )
                            sendFn = transportSend
                            true
                        }
                    } else {
                        false
                    }

                if (!canSendLiveSession) {
                    if (!isDm || peerKey == null || peerKey.startsWith("pid:")) {
                        return false
                    }
                    offlineRecipientPeerKey = peerKey
                    offlineRecipientPubKey = contactEntries[peerKey]?.e2eePublicKey
                }

                val localItem =
                    TogetherChatMessageItem(
                        messageId = messageId,
                        threadId = threadId,
                        senderId = myIdForBubble,
                        senderName = mySenderName,
                        text = cleanText,
                        sentAtMs = sentAtMs,
                        isFromMe = true,
                        kind = "text",
                        replyToMessageId = replyTo?.messageId,
                        replyToSenderName = replyTo?.senderName,
                        replyToPreview = replyPreview,
                        sharedTrack = sharedTrack,
                    )

                appendMessageLocked(threadId, localItem, sessionId = currentSessionId.ifBlank { "inbox" })
                publishStateLocked()
            }

            if (packet != null) {
                sendFn?.invoke(packet!!)
            } else if (offlineRecipientPeerKey != null && payloadToSend != null) {
                scope.launch {
                    sendInboxEnvelope(
                        recipientPeerKey = offlineRecipientPeerKey!!,
                        recipientPubKey = offlineRecipientPubKey,
                        payload = payloadToSend!!,
                        kind = "dm",
                        sentAtMs = sentAtMs,
                    )
                }
            }
            return true
        }

        fun sendTogetherInvite(
            peerKey: String,
            invite: TogetherChatInvitePayload,
            customText: String = "",
        ): Boolean {
            val cleanPeerKey = peerKey.trim()
            if (cleanPeerKey.isBlank()) return false
            val threadId = TogetherChatState.dmThreadId(cleanPeerKey)
            val messageId = UUID.randomUUID().toString()
            val sentAtMs = System.currentTimeMillis()
            val cleanText = customText.trim()

            var livePacket: ChatPacket? = null
            var sendFn: ((TogetherMessage) -> Unit)? = null
            var recipientPubKey: String? = null
            var payloadToSend: TogetherChatPlaintextPayload? = null

            synchronized(lock) {
                val mySenderName = selfDisplayName.ifBlank { invite.hostName.ifBlank { "Friend" } }
                val myIdForBubble = selfParticipantId.ifBlank { selfPeerKey.ifBlank { "me" } }

                val payload =
                    TogetherChatPlaintextPayload(
                        messageId = messageId,
                        kind = "together_invite",
                        text = cleanText,
                        senderPeerKey = selfPeerKey,
                        invitePayload = invite,
                    )
                payloadToSend = payload
                recipientPubKey = contactEntries[cleanPeerKey]?.e2eePublicKey

                val participantId = peerKeyToParticipant[cleanPeerKey]
                val dmKey = participantId?.let { dmKeys[it] }
                if (currentSessionId.isNotBlank() && selfParticipantId.isNotBlank() && participantId != null && dmKey != null) {
                    val (iv, ciphertext) =
                        TogetherCrypto.encryptPayload(
                            key = dmKey,
                            payload = payload,
                            sessionId = currentSessionId,
                            senderId = selfParticipantId,
                            scope = TogetherChatScope.DM,
                            recipientId = participantId,
                            keyVersion = 1,
                        )
                    livePacket =
                        ChatPacket(
                            sessionId = currentSessionId,
                            senderId = selfParticipantId,
                            recipientId = participantId,
                            scope = TogetherChatScope.DM,
                            keyVersion = 1,
                            iv = iv,
                            ciphertext = ciphertext,
                            sentAtMs = sentAtMs,
                        )
                    sendFn = transportSend
                }

                val localItem =
                    TogetherChatMessageItem(
                        messageId = messageId,
                        threadId = threadId,
                        senderId = myIdForBubble,
                        senderName = mySenderName,
                        text = cleanText,
                        sentAtMs = sentAtMs,
                        isFromMe = true,
                        kind = "together_invite",
                        invitePayload = invite,
                    )
                appendMessageLocked(threadId, localItem, sessionId = invite.sessionId)
                publishStateLocked()
            }

            livePacket?.let { sendFn?.invoke(it) }
            if (!cleanPeerKey.startsWith("pid:") && payloadToSend != null) {
                scope.launch {
                    sendInboxEnvelope(
                        recipientPeerKey = cleanPeerKey,
                        recipientPubKey = recipientPubKey,
                        payload = payloadToSend!!,
                        kind = "together_invite",
                        sentAtMs = sentAtMs,
                    )
                }
            }
            return true
        }

        fun sendReaction(
            threadId: String,
            targetMessageId: String,
            emoji: String,
        ): Boolean {
            val packet: ChatPacket?
            val sendFn: ((TogetherMessage) -> Unit)?

            synchronized(lock) {
                val isDm = threadId.startsWith("dm:")
                val peerKey = if (isDm) threadId.removePrefix("dm:") else null
                val reactorKey = selfPeerKey.ifBlank { selfParticipantId.ifBlank { "me" } }

                toggleReactionLocked(
                    threadId = threadId,
                    targetMessageId = targetMessageId,
                    reactorId = reactorKey,
                    emoji = emoji,
                )

                if (currentSessionId.isNotBlank() && selfParticipantId.isNotBlank()) {
                    val scopeType = if (isDm) TogetherChatScope.DM else TogetherChatScope.ROOM
                    val recipientParticipantId = if (isDm) peerKey?.let { peerKeyToParticipant[it] } else null
                    val key: SecretKey?
                    val keyVer: Int
                    if (isDm) {
                        key = recipientParticipantId?.let { dmKeys[it] }
                        keyVer = 1
                    } else {
                        keyVer = currentRoomKeyVersion
                        key = roomKeys[keyVer]
                    }

                    if (key != null) {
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
                                scope = scopeType,
                                recipientId = recipientParticipantId,
                                keyVersion = keyVer,
                            )
                        packet =
                            ChatPacket(
                                sessionId = currentSessionId,
                                senderId = selfParticipantId,
                                recipientId = recipientParticipantId,
                                scope = scopeType,
                                keyVersion = keyVer,
                                iv = iv,
                                ciphertext = ciphertext,
                                sentAtMs = System.currentTimeMillis(),
                            )
                        sendFn = transportSend
                    } else {
                        packet = null
                        sendFn = null
                    }
                } else {
                    packet = null
                    sendFn = null
                }
                publishStateLocked()
            }

            if (packet != null) {
                sendFn?.invoke(packet)
            }
            return true
        }

        fun sendTyping(
            threadId: String,
            isTyping: Boolean,
        ) {
            if (!settingsState.showTypingIndicators) return
            val packet: ChatTyping
            val sendFn: ((TogetherMessage) -> Unit)?
            synchronized(lock) {
                if (currentSessionId.isBlank() || selfParticipantId.isBlank()) return
                val isDm = threadId.startsWith("dm:")
                val scopeType = if (isDm) TogetherChatScope.DM else TogetherChatScope.ROOM
                val recipientParticipantId =
                    if (isDm) {
                        val peerKey = threadId.removePrefix("dm:")
                        peerKeyToParticipant[peerKey] ?: return
                    } else {
                        null
                    }
                packet =
                    ChatTyping(
                        sessionId = currentSessionId,
                        senderId = selfParticipantId,
                        recipientId = recipientParticipantId,
                        scope = scopeType,
                        isTyping = isTyping,
                    )
                sendFn = transportSend
            }
            sendFn?.invoke(packet)
        }

        fun updateContactPriorityAndRelation(
            peerKey: String,
            relation: TogetherChatRelation,
            customRelationLabel: String?,
            customNickname: String?,
            priorityRank: Int,
            isPinned: Boolean,
        ) {
            synchronized(lock) {
                val existing =
                    contactEntries[peerKey]
                        ?: TogetherChatContactEntity(
                            peerKey = peerKey,
                            displayName = livePeerSnapshots[peerKey]?.displayName ?: "Friend",
                        )
                val updated =
                    existing.copy(
                        customNickname = customNickname?.trim()?.takeIf { it.isNotBlank() },
                        relation = relation.storageKey,
                        customRelationLabel =
                            if (relation == TogetherChatRelation.CUSTOM) {
                                customRelationLabel?.trim()?.takeIf { it.isNotBlank() }
                            } else {
                                null
                            },
                        priorityRank = priorityRank,
                        isPinned = isPinned,
                    )
                contactEntries[peerKey] = updated
                scope.launch {
                    runCatching { chatDao.upsertContact(updated) }
                }
                publishStateLocked()
            }
        }

        fun updateGlobalWallpaper(
            type: TogetherChatWallpaperType,
            value: String,
            dim: Float? = null,
            blur: Float? = null,
        ) {
            scope.launch {
                runCatching {
                    context.dataStore.edit { prefs ->
                        prefs[TogetherChatWallpaperTypeKey] = type.key
                        prefs[TogetherChatWallpaperValueKey] = value
                        if (dim != null) prefs[TogetherChatWallpaperDimKey] = dim.coerceIn(0f, 0.85f)
                        if (blur != null) prefs[TogetherChatWallpaperBlurKey] = blur.coerceIn(0f, 30f)
                    }
                }
            }
        }

        fun updateWallpaperSliders(
            dim: Float,
            blur: Float,
        ) {
            scope.launch {
                runCatching {
                    context.dataStore.edit { prefs ->
                        prefs[TogetherChatWallpaperDimKey] = dim.coerceIn(0f, 0.85f)
                        prefs[TogetherChatWallpaperBlurKey] = blur.coerceIn(0f, 30f)
                    }
                }
            }
        }

        fun setCustomWallpaperFromUri(
            uri: Uri,
            targetThreadId: String? = null,
        ) {
            scope.launch {
                val savedPath =
                    runCatching {
                        val dir = File(context.filesDir, "chat_wallpapers").apply { mkdirs() }
                        val safeName =
                            if (targetThreadId != null) {
                                "wp_${targetThreadId.replace("[^a-zA-Z0-9_-]".toRegex(), "_")}_${System.currentTimeMillis()}.jpg"
                            } else {
                                "wp_global_${System.currentTimeMillis()}.jpg"
                            }
                        val outFile = File(dir, safeName)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            outFile.outputStream().use { output -> input.copyTo(output) }
                        } ?: return@runCatching null
                        outFile.absolutePath
                    }.getOrNull() ?: return@launch

                if (targetThreadId == null) {
                    updateGlobalWallpaper(TogetherChatWallpaperType.CUSTOM, savedPath)
                } else {
                    setThreadCustomWallpaperPath(targetThreadId, savedPath)
                }
            }
        }

        fun setThreadCustomWallpaperPath(
            threadId: String,
            path: String?,
        ) {
            synchronized(lock) {
                val existing =
                    threadMetaMap[threadId]
                        ?: TogetherChatThreadEntity(
                            threadId = threadId,
                            isRoom = threadId == TogetherChatState.RoomThreadId,
                            peerKey = if (threadId.startsWith("dm:")) threadId.removePrefix("dm:") else null,
                            title =
                                if (threadId == TogetherChatState.RoomThreadId) {
                                    "Everyone"
                                } else {
                                    contactEntries[threadId.removePrefix("dm:")]?.displayName ?: "Friend"
                                },
                        )
                val updated = existing.copy(customWallpaperPath = path)
                threadMetaMap[threadId] = updated
                if (threadId.startsWith("dm:")) {
                    val pk = threadId.removePrefix("dm:")
                    contactEntries[pk]?.let { c ->
                        val nextC = c.copy(customWallpaperPath = path)
                        contactEntries[pk] = nextC
                        scope.launch { runCatching { chatDao.upsertContact(nextC) } }
                    }
                }
                scope.launch { runCatching { chatDao.upsertThread(updated) } }
                publishStateLocked()
            }
        }

        fun updateChatPreference(
            saveHistory: Boolean? = null,
            showTyping: Boolean? = null,
            bubbleStyle: TogetherChatBubbleStyle? = null,
            soundAlerts: Boolean? = null,
        ) {
            scope.launch {
                runCatching {
                    context.dataStore.edit { prefs ->
                        saveHistory?.let { prefs[TogetherChatSaveHistoryKey] = it }
                        showTyping?.let { prefs[TogetherChatShowTypingKey] = it }
                        bubbleStyle?.let { prefs[TogetherChatBubbleStyleKey] = it.key }
                        soundAlerts?.let { prefs[TogetherChatSoundAlertsKey] = it }
                    }
                }
            }
        }

        fun clearThreadHistory(threadId: String) {
            synchronized(lock) {
                threadsMap.remove(threadId)
                unreadCounts.remove(threadId)
                threadMetaMap[threadId]?.let { t ->
                    threadMetaMap[threadId] =
                        t.copy(
                            lastMessageId = null,
                            lastSenderName = null,
                            lastSenderIsMe = false,
                            lastMessagePreview = null,
                            lastMessageAtMs = 0L,
                            unreadCount = 0,
                        )
                }
                publishStateLocked()
            }
            scope.launch {
                runCatching {
                    chatDao.deleteMessagesForThread(threadId)
                    threadMetaMap[threadId]?.let { chatDao.upsertThread(it) }
                }
            }
        }

        fun clearAllChatHistory() {
            synchronized(lock) {
                threadsMap.clear()
                unreadCounts.clear()
                threadMetaMap.clear()
                publishStateLocked()
            }
            scope.launch {
                runCatching {
                    chatDao.clearAllMessages()
                    chatDao.clearAllThreads()
                }
            }
        }

        fun resetContactKey(peerKey: String) {
            val cleanPeerKey = peerKey.trim()
            if (cleanPeerKey.isBlank()) return
            var updatedToPersist: TogetherChatContactEntity? = null
            synchronized(lock) {
                val existing = contactEntries[cleanPeerKey] ?: return
                val updated = existing.copy(e2eePublicKey = null, safetyCode = null)
                contactEntries[cleanPeerKey] = updated
                updatedToPersist = updated
                livePeerSnapshots[cleanPeerKey]?.let { live ->
                    livePeerSnapshots[cleanPeerKey] = live.copy(safetyCode = null)
                }
                publishStateLocked()
            }
            updatedToPersist?.let { contact ->
                scope.launch { runCatching { chatDao.upsertContact(contact) } }
            }
        }

        private fun stopInboxPollingForSession() {
            inboxPollStoppedForSession = true
            inboxPollJob?.cancel()
            inboxPollJob = null
        }

        private suspend fun claimInboxIfNeeded(): Boolean {
            if (inboxClaimed) return true
            if (inboxPollStoppedForSession) return false
            val myKey = synchronized(lock) { selfPeerKey }
            val myClientId = synchronized(lock) { selfClientId }
            val myInboxToken = getOrCreateInboxToken()
            if (myKey.isBlank() || myClientId.isBlank() || myInboxToken.isBlank()) return false
            val baseUrl = TogetherOnlineEndpoint.baseUrlOrNull(context.dataStore) ?: return false
            val token = BuildConfig.TOGETHER_BEARER_TOKEN.trim().takeIf { it.isNotBlank() }
            val api = TogetherOnlineApi(baseUrl = baseUrl, bearerToken = token)
            return runCatching {
                api.claimInbox(peerKey = myKey, inboxToken = myInboxToken, clientId = myClientId)
                inboxClaimed = true
                true
            }.getOrElse { throwable ->
                if (throwable is CancellationException) throw throwable
                if (throwable is TogetherOnlineApiException && (throwable.statusCode == 401 || throwable.statusCode == 403)) {
                    Timber.tag("TogetherChat").w(
                        throwable,
                        "Inbox claim rejected (%s); stopping inbox polling for this session",
                        throwable.statusCode,
                    )
                    stopInboxPollingForSession()
                } else {
                    Timber.tag("TogetherChat").v(throwable, "Inbox claim failed; will retry")
                }
                false
            }
        }

        private suspend fun <T> withInboxReclaimRetry(
            block: suspend (token: String) -> T,
        ): T {
            val currentToken = getOrCreateInboxToken()
            return try {
                block(currentToken)
            } catch (e: TogetherOnlineApiException) {
                if (e.statusCode != 401 && e.statusCode != 403) throw e
                inboxClaimed = false
                val reclaimed = claimInboxIfNeeded()
                if (!reclaimed) throw e
                val refreshedToken = getOrCreateInboxToken()
                try {
                    block(refreshedToken)
                } catch (retryEx: TogetherOnlineApiException) {
                    if (retryEx.statusCode == 401 || retryEx.statusCode == 403) {
                        Timber.tag("TogetherChat").w(
                            retryEx,
                            "Inbox request unauthorized after reclaim (%s); stopping inbox polling for this session",
                            retryEx.statusCode,
                        )
                        stopInboxPollingForSession()
                    }
                    throw retryEx
                }
            }
        }

        fun syncInboxNow() {
            if (inboxPollStoppedForSession) return
            scope.launch {
                runCatching {
                    val myId = ensureIdentitySync()
                    val myKey = synchronized(lock) { selfPeerKey }
                    val myInboxToken = getOrCreateInboxToken()
                    if (myKey.isBlank() || myInboxToken.isBlank()) return@runCatching
                    val baseUrl = TogetherOnlineEndpoint.baseUrlOrNull(context.dataStore) ?: return@runCatching
                    val token = BuildConfig.TOGETHER_BEARER_TOKEN.trim().takeIf { it.isNotBlank() }
                    val api = TogetherOnlineApi(baseUrl = baseUrl, bearerToken = token)

                    if (!inboxClaimed) {
                        val claimed = claimInboxIfNeeded()
                        if (!claimed && inboxPollStoppedForSession) return@runCatching
                    }

                    val envelopes =
                        withInboxReclaimRetry { tokenToUse ->
                            api.pollInbox(
                                peerKey = myKey,
                                sinceSeq = lastInboxSeq,
                                inboxToken = tokenToUse,
                            )
                        }
                    if (envelopes.isEmpty()) return@runCatching

                    val ackIds = mutableListOf<String>()
                    synchronized(lock) {
                        for (env in envelopes) {
                            if (env.seq > lastInboxSeq) {
                                lastInboxSeq = env.seq
                            }
                            if (env.senderPeerKey == myKey) {
                                ackIds.add(env.id)
                                continue
                            }

                            val existingContact = contactEntries[env.senderPeerKey]
                            val storedPubKey = existingContact?.e2eePublicKey?.trim()?.takeIf { it.isNotBlank() }
                            val incomingPubKey = env.senderPubKey?.trim()?.takeIf { it.isNotBlank() }
                            if (storedPubKey != null && incomingPubKey != null && incomingPubKey != storedPubKey) {
                                Timber.tag("TogetherChat").w(
                                    "Dropping inbox message %s: sender public key changed for peerKey=%s",
                                    env.id,
                                    env.senderPeerKey,
                                )
                                val baseSafety =
                                    existingContact.safetyCode
                                        ?.removePrefix("$TOGETHER_KEY_CHANGED_PREFIX • ")
                                        ?.takeIf { it.isNotBlank() && it != TOGETHER_KEY_CHANGED_PREFIX }
                                        ?: computeSafetyCodeLocked(storedPubKey)
                                val flaggedSafety =
                                    if (baseSafety != null) "$TOGETHER_KEY_CHANGED_PREFIX • $baseSafety" else TOGETHER_KEY_CHANGED_PREFIX
                                val flaggedContact =
                                    existingContact.copy(
                                        safetyCode = flaggedSafety,
                                    )
                                contactEntries[env.senderPeerKey] = flaggedContact
                                scope.launch { runCatching { chatDao.upsertContact(flaggedContact) } }
                                ackIds.add(env.id)
                                continue
                            }

                            var payload: TogetherChatPlaintextPayload? = null
                            var decryptedOk = false
                            if (!env.iv.isNullOrBlank() && !env.ciphertext.isNullOrBlank() && incomingPubKey != null) {
                                payload =
                                    runCatching {
                                        val inboxKey =
                                            TogetherCrypto.deriveInboxKey(
                                                myPrivateKey = myId.keyPair.private,
                                                peerPublicKeyBase64 = incomingPubKey,
                                                peerKeyA = myKey,
                                                peerKeyB = env.senderPeerKey,
                                            )
                                        TogetherCrypto.decryptInboxPayload(
                                            key = inboxKey,
                                            ivBase64 = env.iv,
                                            ciphertextBase64 = env.ciphertext,
                                            senderPeerKey = env.senderPeerKey,
                                            recipientPeerKey = myKey,
                                            messageId = env.id,
                                        )
                                    }.getOrNull()
                                if (payload != null) {
                                    decryptedOk = true
                                }
                            }
                            if (payload == null && !env.payloadJson.isNullOrBlank()) {
                                payload =
                                    runCatching {
                                        TogetherJson.json.decodeFromString(
                                            TogetherChatPlaintextPayload.serializer(),
                                            env.payloadJson,
                                        )
                                    }.getOrNull()
                            }
                            if (payload == null) {
                                ackIds.add(env.id)
                                continue
                            }

                            if (storedPubKey != null && !decryptedOk && payload.invitePayload == null) {
                                ackIds.add(env.id)
                                continue
                            }

                            val resolvedPubKey = if (decryptedOk) (storedPubKey ?: incomingPubKey) else storedPubKey
                            val resolvedSafetyCode =
                                existingContact?.safetyCode?.takeIf { it.isNotBlank() }
                                    ?: if (decryptedOk) resolvedPubKey?.let { computeSafetyCodeLocked(it) } else null
                            val resolvedDisplayName =
                                when {
                                    existingContact == null -> env.senderName.ifBlank { "Friend" }
                                    decryptedOk -> env.senderName.ifBlank { existingContact.displayName }
                                    else -> existingContact.displayName
                                }
                            val updatedContact =
                                (existingContact ?: TogetherChatContactEntity(peerKey = env.senderPeerKey, displayName = resolvedDisplayName))
                                    .copy(
                                        displayName = resolvedDisplayName,
                                        e2eePublicKey = resolvedPubKey,
                                        safetyCode = resolvedSafetyCode,
                                        lastSeenAtMs = maxOf(existingContact?.lastSeenAtMs ?: 0L, env.sentAtMs),
                                    )
                            contactEntries[env.senderPeerKey] = updatedContact
                            scope.launch { runCatching { chatDao.upsertContact(updatedContact) } }

                            val threadId = TogetherChatState.dmThreadId(env.senderPeerKey)
                            val senderDisplay = updatedContact.customNickname ?: updatedContact.displayName
                            val item =
                                TogetherChatMessageItem(
                                    messageId = payload.messageId,
                                    threadId = threadId,
                                    senderId = env.senderPeerKey,
                                    senderName = senderDisplay,
                                    text = payload.text,
                                    sentAtMs = env.sentAtMs,
                                    isFromMe = false,
                                    kind = payload.kind,
                                    replyToMessageId = payload.replyToMessageId,
                                    replyToSenderName = payload.replyToSenderName,
                                    replyToPreview = payload.replyToPreview,
                                    sharedTrack = payload.sharedTrack,
                                    invitePayload = payload.invitePayload,
                                )
                            val inserted = appendMessageLocked(threadId, item, sessionId = payload.invitePayload?.sessionId ?: "inbox")
                            val alreadyStored = threadsMap[threadId]?.any { it.messageId == item.messageId } == true
                            if (inserted || alreadyStored) {
                                ackIds.add(env.id)
                            }
                            if (inserted && openThreadId != threadId) {
                                unreadCounts[threadId] = (unreadCounts[threadId] ?: 0) + 1
                                threadMetaMap[threadId]?.let { tm ->
                                    val nextTm = tm.copy(unreadCount = unreadCounts[threadId] ?: 0)
                                    threadMetaMap[threadId] = nextTm
                                    scope.launch { runCatching { chatDao.upsertThread(nextTm) } }
                                }
                            }
                        }
                        publishStateLocked()
                    }
                    if (ackIds.isNotEmpty()) {
                        withInboxReclaimRetry { tokenToUse ->
                            api.ackInbox(peerKey = myKey, messageIds = ackIds, inboxToken = tokenToUse)
                        }
                    }
                }.onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Timber.tag("TogetherChat").v(throwable, "Inbox sync failed")
                }
            }
        }

        private suspend fun sendInboxEnvelope(
            recipientPeerKey: String,
            recipientPubKey: String?,
            payload: TogetherChatPlaintextPayload,
            kind: String,
            sentAtMs: Long,
        ) {
            val myId = ensureIdentitySync()
            val myKey = selfPeerKey
            if (myKey.isBlank()) return
            val baseUrl = TogetherOnlineEndpoint.baseUrlOrNull(context.dataStore) ?: return
            val token = BuildConfig.TOGETHER_BEARER_TOKEN.trim().takeIf { it.isNotBlank() }
            val api = TogetherOnlineApi(baseUrl = baseUrl, bearerToken = token)

            var iv: String? = null
            var ciphertext: String? = null
            var fallbackPayloadJson: String? = null

            if (!recipientPubKey.isNullOrBlank()) {
                val encrypted =
                    runCatching {
                        val key =
                            TogetherCrypto.deriveInboxKey(
                                myPrivateKey = myId.keyPair.private,
                                peerPublicKeyBase64 = recipientPubKey,
                                peerKeyA = myKey,
                                peerKeyB = recipientPeerKey,
                            )
                        TogetherCrypto.encryptInboxPayload(
                            key = key,
                            payload = payload,
                            senderPeerKey = myKey,
                            recipientPeerKey = recipientPeerKey,
                            messageId = payload.messageId,
                        )
                    }.getOrNull()
                if (encrypted != null) {
                    iv = encrypted.first
                    ciphertext = encrypted.second
                }
            }
            if (ciphertext == null) {
                fallbackPayloadJson =
                    TogetherJson.json.encodeToString(TogetherChatPlaintextPayload.serializer(), payload)
            }

            runCatching {
                api.sendInboxMessage(
                    TogetherInboxSendRequest(
                        id = payload.messageId,
                        recipientPeerKey = recipientPeerKey,
                        senderPeerKey = myKey,
                        senderName = selfDisplayName.ifBlank { Build.MODEL ?: "Friend" },
                        senderPubKey = myId.publicKeyBase64,
                        kind = kind,
                        iv = iv,
                        ciphertext = ciphertext,
                        payloadJson = fallbackPayloadJson,
                        sentAtMs = sentAtMs,
                    ),
                )
            }
        }

        private fun registerPeerKeyLocked(entry: TogetherChatParticipantKey) {
            if (entry.participantId == selfParticipantId) return
            val pub = entry.e2eePublicKey.trim()
            if (pub.isBlank()) return
            val effectivePeerKey = entry.peerKey.trim().ifBlank { "pid:${entry.participantId}" }
            if (effectivePeerKey == selfPeerKey) return

            participantToPeerKey[entry.participantId] = effectivePeerKey
            peerKeyToParticipant[effectivePeerKey] = entry.participantId
            onlinePeerKeys.add(effectivePeerKey)

            val derivedKey = deriveDmKeyLocked(entry.participantId, pub)
            if (derivedKey != null) {
                dmKeys[entry.participantId] = derivedKey
            }
            val safetyCode = computeSafetyCodeLocked(pub)
            val cleanName = entry.displayName.trim().ifBlank { "Guest" }

            livePeerSnapshots[effectivePeerKey] =
                LivePeerInfo(
                    participantId = entry.participantId,
                    peerKey = effectivePeerKey,
                    displayName = cleanName,
                    isHost = entry.isHost,
                    e2eePublicKey = pub,
                    e2eeReady = derivedKey != null,
                    safetyCode = safetyCode,
                )

            val now = System.currentTimeMillis()
            val prevContact = contactEntries[effectivePeerKey]
            val updatedContact =
                (prevContact ?: TogetherChatContactEntity(peerKey = effectivePeerKey, displayName = cleanName)).copy(
                    displayName = cleanName,
                    e2eePublicKey = pub,
                    safetyCode = safetyCode ?: prevContact?.safetyCode,
                    lastSeenAtMs = now,
                )
            contactEntries[effectivePeerKey] = updatedContact

            val dmThreadId = TogetherChatState.dmThreadId(effectivePeerKey)
            if (!threadMetaMap.containsKey(dmThreadId)) {
                val newThread =
                    TogetherChatThreadEntity(
                        threadId = dmThreadId,
                        isRoom = false,
                        peerKey = effectivePeerKey,
                        title = cleanName,
                    )
                threadMetaMap[dmThreadId] = newThread
                scope.launch { runCatching { chatDao.upsertThread(newThread) } }
            }
            scope.launch { runCatching { chatDao.upsertContact(updatedContact) } }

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
                    sessionId = currentSessionId.ifBlank { "ozone-together" },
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
            peerKeyToParticipant.values.forEach { participantId ->
                val dmKey = dmKeys[participantId] ?: return@forEach
                shareRoomKeyWithPeerLocked(participantId, dmKey)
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

            val senderPeerKey =
                payload.senderPeerKey?.takeIf { it.isNotBlank() }
                    ?: participantToPeerKey[packet.senderId]
                    ?: "pid:${packet.senderId}"

            val threadId =
                if (packet.scope == TogetherChatScope.DM) {
                    TogetherChatState.dmThreadId(senderPeerKey)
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
                    reactorId = senderPeerKey,
                    emoji = emoji,
                )
                return
            }

            val contact = contactEntries[senderPeerKey]
            val livePeer = livePeerSnapshots[senderPeerKey]
            val senderName =
                contact?.customNickname?.takeIf { it.isNotBlank() }
                    ?: livePeer?.displayName
                    ?: contact?.displayName
                    ?: "Friend"

            val item =
                TogetherChatMessageItem(
                    messageId = payload.messageId,
                    threadId = threadId,
                    senderId = senderPeerKey,
                    senderName = senderName,
                    text = payload.text,
                    sentAtMs = packet.sentAtMs,
                    isFromMe = false,
                    kind = payload.kind,
                    replyToMessageId = payload.replyToMessageId,
                    replyToSenderName = payload.replyToSenderName,
                    replyToPreview = payload.replyToPreview,
                    sharedTrack = payload.sharedTrack,
                    invitePayload = payload.invitePayload,
                )
            val inserted = appendMessageLocked(threadId, item, sessionId = currentSessionId)

            if (inserted && openThreadId != threadId) {
                val nextUnread = (unreadCounts[threadId] ?: 0) + 1
                unreadCounts[threadId] = nextUnread
                threadMetaMap[threadId]?.let { tm ->
                    val nextTm = tm.copy(unreadCount = nextUnread)
                    threadMetaMap[threadId] = nextTm
                    scope.launch { runCatching { chatDao.upsertThread(nextTm) } }
                }
            }
        }

        private fun appendMessageLocked(
            threadId: String,
            item: TogetherChatMessageItem,
            sessionId: String,
        ): Boolean {
            val existing = threadsMap[threadId].orEmpty()
            if (existing.any { it.messageId == item.messageId }) return false
            threadsMap[threadId] = (existing + item).takeLast(500)

            val previewBody =
                when {
                    item.kind == "together_invite" ->
                        item.text.ifBlank { context.getString(R.string.together_chat_invite_preview) }
                    item.text.isNotBlank() -> item.text
                    item.sharedTrack != null -> "🎵 ${item.sharedTrack.title}"
                    else -> ""
                }

            val prevMeta = threadMetaMap[threadId]
            val peerKey = if (threadId.startsWith("dm:")) threadId.removePrefix("dm:") else null
            val title =
                if (threadId == TogetherChatState.RoomThreadId) {
                    context.getString(R.string.together_chat_room_name)
                } else {
                    contactEntries[peerKey]?.let { it.customNickname ?: it.displayName }
                        ?: prevMeta?.title
                        ?: item.senderName
                }

            val updatedMeta =
                (prevMeta ?: TogetherChatThreadEntity(
                    threadId = threadId,
                    isRoom = threadId == TogetherChatState.RoomThreadId,
                    peerKey = peerKey,
                    title = title,
                )).copy(
                    title = title,
                    lastMessageId = item.messageId,
                    lastSenderName = item.senderName,
                    lastSenderIsMe = item.isFromMe,
                    lastMessagePreview = previewBody,
                    lastMessageAtMs = item.sentAtMs,
                    unreadCount = unreadCounts[threadId] ?: 0,
                )
            threadMetaMap[threadId] = updatedMeta

            if (settingsState.saveHistory) {
                val entity = item.toEntity(sessionId = sessionId)
                scope.launch {
                    runCatching {
                        chatDao.insertMessage(entity)
                        chatDao.upsertThread(updatedMeta)
                    }
                }
            }
            return true
        }

        private fun toggleReactionLocked(
            threadId: String,
            targetMessageId: String,
            reactorId: String,
            emoji: String,
        ) {
            val list = threadsMap[threadId] ?: return
            var updatedReactionsJson: String? = null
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
                        updatedReactionsJson = TogetherJson.json.encodeToString(reactionsSerializer, updated)
                        msg.copy(reactions = updated)
                    }
                }
            val rJson = updatedReactionsJson
            if (rJson != null && settingsState.saveHistory) {
                scope.launch {
                    runCatching { chatDao.updateReactions(targetMessageId, rJson) }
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

        private fun startInboxPollingLoop() {
            if (inboxPollStoppedForSession) return
            if (inboxPollJob?.isActive == true) return
            inboxPollJob =
                scope.launch {
                    while (!inboxPollStoppedForSession) {
                        syncInboxNow()
                        delay(4500)
                    }
                }
        }

        private fun clearSessionOnlyLocked() {
            transportSend = null
            currentSessionId = ""
            selfParticipantId = ""
            isHostRole = false
            roomKeys.clear()
            currentRoomKeyVersion = 1
            roomKeySharedTo.clear()
            dmKeys.clear()
            participantToPeerKey.clear()
            peerKeyToParticipant.clear()
            onlinePeerKeys.clear()
            livePeerSnapshots.clear()
            roomTypingPeers.clear()
            dmTypingPeers.clear()
            pendingKeyShares.clear()
        }

        private fun publishStateLocked() {
            val roomKey = roomKeys[currentRoomKeyVersion]
            val roomSafety =
                roomKey?.let {
                    runCatching { TogetherCrypto.computeRoomSafetyCode(it, currentSessionId) }.getOrNull()
                }
            val roomMsgs = threadsMap[TogetherChatState.RoomThreadId].orEmpty()
            val lastRoom = roomMsgs.lastOrNull()
            val roomMeta = threadMetaMap[TogetherChatState.RoomThreadId]
            val roomSenderName = lastRoom?.senderName ?: roomMeta?.lastSenderName
            val roomSenderIsMe = lastRoom?.isFromMe ?: roomMeta?.lastSenderIsMe ?: false
            val roomPreviewBody =
                lastRoom?.let { msg ->
                    when {
                        msg.kind == "together_invite" ->
                            msg.text.ifBlank { "🎵 Together Invite" }
                        msg.text.isNotBlank() -> msg.text
                        msg.sharedTrack != null -> "🎵 ${msg.sharedTrack.title}"
                        else -> ""
                    }
                } ?: roomMeta?.lastMessagePreview
            val roomFormattedPreview =
                roomPreviewBody?.let { body ->
                    val prefix = if (roomSenderIsMe) "You" else roomSenderName ?: "Someone"
                    "$prefix: $body"
                }

            val allPeerKeys = (contactEntries.keys + livePeerSnapshots.keys).toSet()
            val peerList =
                allPeerKeys
                    .filter { it != selfPeerKey }
                    .map { pk ->
                        val contact = contactEntries[pk]
                        val live = livePeerSnapshots[pk]
                        val dmId = TogetherChatState.dmThreadId(pk)
                        val dmMsgs = threadsMap[dmId].orEmpty()
                        val lastDm = dmMsgs.lastOrNull()
                        val dmMeta = threadMetaMap[dmId]

                        val lastSenderIsMe = lastDm?.isFromMe ?: dmMeta?.lastSenderIsMe ?: false
                        val lastSenderName =
                            if (lastSenderIsMe) {
                                "You"
                            } else {
                                lastDm?.senderName ?: dmMeta?.lastSenderName ?: contact?.customNickname ?: contact?.displayName
                            }
                        val previewBody =
                            lastDm?.let { msg ->
                                when {
                                    msg.kind == "together_invite" ->
                                        msg.text.ifBlank { "🎵 Together Invite" }
                                    msg.text.isNotBlank() -> msg.text
                                    msg.sharedTrack != null -> "🎵 ${msg.sharedTrack.title}"
                                    else -> ""
                                }
                            } ?: dmMeta?.lastMessagePreview
                        val formattedPreview =
                            previewBody?.let { body ->
                                val prefix = if (lastSenderIsMe) "You" else (lastSenderName ?: "Friend")
                                "$prefix: $body"
                            }

                        val participantId = live?.participantId ?: peerKeyToParticipant[pk].orEmpty()
                        val isOnline = live != null && onlinePeerKeys.contains(pk)
                        val e2eePub = live?.e2eePublicKey ?: contact?.e2eePublicKey.orEmpty()
                        val canOffline = !pk.startsWith("pid:")

                        TogetherChatPeer(
                            participantId = participantId,
                            peerKey = pk,
                            displayName = live?.displayName ?: contact?.displayName ?: "Friend",
                            customNickname = contact?.customNickname,
                            relation = TogetherChatRelation.fromKey(contact?.relation),
                            customRelationLabel = contact?.customRelationLabel,
                            priorityRank = contact?.priorityRank ?: 0,
                            isPinned = contact?.isPinned ?: false,
                            isHost = live?.isHost ?: false,
                            isOnlineInSession = isOnline,
                            e2eePublicKey = e2eePub,
                            e2eeReady = live?.e2eeReady ?: false,
                            canSendOffline = canOffline,
                            safetyCode = contact?.safetyCode?.takeIf { it.startsWith(TOGETHER_KEY_CHANGED_PREFIX) } ?: live?.safetyCode ?: contact?.safetyCode,
                            unreadCount = unreadCounts[dmId] ?: 0,
                            isTypingInDm = participantId.isNotBlank() && dmTypingPeers.containsKey(participantId),
                            lastSenderName = lastSenderName,
                            lastSenderIsMe = lastSenderIsMe,
                            lastMessagePreview = formattedPreview,
                            lastMessageAtMs = lastDm?.sentAtMs ?: dmMeta?.lastMessageAtMs,
                            customWallpaperPath = dmMeta?.customWallpaperPath ?: contact?.customWallpaperPath,
                        )
                    }.sortedWith(
                        compareByDescending<TogetherChatPeer> { it.isPinned }
                            .thenByDescending { it.effectivePriorityScore }
                            .thenByDescending { it.isOnlineInSession }
                            .thenByDescending { it.lastMessageAtMs ?: 0L }
                            .thenBy { it.effectiveName.lowercase() },
                    )

            val typingNames =
                roomTypingPeers.keys.mapNotNull { pid ->
                    val pk = participantToPeerKey[pid]
                    pk?.let { contactEntries[it]?.customNickname ?: livePeerSnapshots[it]?.displayName ?: contactEntries[it]?.displayName }
                }

            _state.value =
                TogetherChatState(
                    active = currentSessionId.isNotBlank(),
                    sessionId = currentSessionId,
                    selfParticipantId = selfParticipantId,
                    selfPeerKey = selfPeerKey,
                    selfDisplayName = selfDisplayName,
                    isHost = isHostRole,
                    roomEncryptedReady = roomKey != null,
                    roomSafetyCode = roomSafety,
                    roomUnreadCount = unreadCounts[TogetherChatState.RoomThreadId] ?: 0,
                    roomLastSenderName = roomSenderName,
                    roomLastSenderIsMe = roomSenderIsMe,
                    roomLastMessagePreview = roomFormattedPreview,
                    roomLastMessageAtMs = lastRoom?.sentAtMs ?: roomMeta?.lastMessageAtMs,
                    roomCustomWallpaperPath = roomMeta?.customWallpaperPath,
                    roomTypingPeerNames = typingNames,
                    peers = peerList,
                    threads = threadsMap.toMap(),
                    activeOpenThreadId = openThreadId,
                    settings = settingsState,
                    historyLoaded = historyLoaded,
                )
        }

        private fun TogetherChatMessageItem.toEntity(sessionId: String): TogetherChatMessageEntity =
            TogetherChatMessageEntity(
                messageId = messageId,
                threadId = threadId,
                sessionId = sessionId,
                senderPeerKey = senderId,
                senderName = senderName,
                text = text,
                sentAtMs = sentAtMs,
                isFromMe = isFromMe,
                kind = kind,
                replyToMessageId = replyToMessageId,
                replyToSenderName = replyToSenderName,
                replyToPreview = replyToPreview,
                sharedTrackJson =
                    sharedTrack?.let {
                        TogetherJson.json.encodeToString(TogetherTrack.serializer(), it)
                    },
                inviteJson =
                    invitePayload?.let {
                        TogetherJson.json.encodeToString(TogetherChatInvitePayload.serializer(), it)
                    },
                reactionsJson = TogetherJson.json.encodeToString(reactionsSerializer, reactions),
            )

        private fun TogetherChatMessageEntity.toModel(): TogetherChatMessageItem =
            TogetherChatMessageItem(
                messageId = messageId,
                threadId = threadId,
                senderId = senderPeerKey,
                senderName = senderName,
                text = text,
                sentAtMs = sentAtMs,
                isFromMe = isFromMe,
                kind = kind,
                replyToMessageId = replyToMessageId,
                replyToSenderName = replyToSenderName,
                replyToPreview = replyToPreview,
                sharedTrack =
                    sharedTrackJson?.let {
                        runCatching { TogetherJson.json.decodeFromString(TogetherTrack.serializer(), it) }.getOrNull()
                    },
                invitePayload =
                    inviteJson?.let {
                        runCatching { TogetherJson.json.decodeFromString(TogetherChatInvitePayload.serializer(), it) }.getOrNull()
                    },
                reactions =
                    runCatching {
                        TogetherJson.json.decodeFromString(reactionsSerializer, reactionsJson)
                    }.getOrElse { emptyMap() },
            )
    }
