/*
 * YumaPlayer (2026) | Modified work by MuwMix
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import moe.rukamori.archivetune.playback.together.*

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.rukamori.archivetune.together.db.TogetherChatRelation
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.TogetherAllowGuestsToAddTracksKey
import moe.rukamori.archivetune.constants.TogetherAllowGuestsToControlPlaybackKey
import moe.rukamori.archivetune.constants.TogetherDefaultPortKey
import moe.rukamori.archivetune.constants.TogetherDisplayNameKey
import moe.rukamori.archivetune.constants.TogetherLastJoinLinkKey
import moe.rukamori.archivetune.constants.TogetherOnlineServersKey
import moe.rukamori.archivetune.constants.TogetherRequireHostApprovalToJoinKey
import moe.rukamori.archivetune.constants.TogetherWelcomeShownKey
import moe.rukamori.archivetune.playback.MusicService
import moe.rukamori.archivetune.playback.together.approveTogetherParticipant
import moe.rukamori.archivetune.playback.together.banTogetherParticipant
import moe.rukamori.archivetune.playback.together.joinTogether
import moe.rukamori.archivetune.playback.together.joinTogetherOnline
import moe.rukamori.archivetune.playback.together.kickTogetherParticipant
import moe.rukamori.archivetune.playback.together.leaveTogether
import moe.rukamori.archivetune.playback.together.startTogetherHost
import moe.rukamori.archivetune.playback.together.startTogetherOnlineHost
import moe.rukamori.archivetune.playback.together.transferTogetherHostOwnership
import moe.rukamori.archivetune.playback.together.updateTogetherSettings
import moe.rukamori.archivetune.utils.dataStore
import javax.inject.Inject
import javax.inject.Singleton

enum class MusicTogetherConnectionMode {
    LAN,
    ONLINE,
}

data class MusicTogetherPreferences(
    val displayName: String,
    val port: Int,
    val allowGuestsToAddTracks: Boolean,
    val allowGuestsToControlPlayback: Boolean,
    val requireHostApprovalToJoin: Boolean,
    val lastJoinLink: String,
    val welcomeShown: Boolean,
    val onlineServersRaw: String = "",
)

data class MusicTogetherSnapshot(
    val preferences: MusicTogetherPreferences,
    val sessionState: TogetherSessionState,
)

@Singleton
class MusicTogetherRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val chatManager: TogetherChatManager,
    ) {
        private val serviceFlow = MutableStateFlow<MusicService?>(null)
        val chatState: StateFlow<TogetherChatState> = chatManager.state

        val preferences: Flow<MusicTogetherPreferences> =
            context.dataStore.data
                .map { preferences ->
                    MusicTogetherPreferences(
                        displayName =
                            preferences[TogetherDisplayNameKey]
                                ?: Build.MODEL?.takeIf { it.isNotBlank() }
                                ?: context.getString(R.string.app_name),
                        port = preferences[TogetherDefaultPortKey] ?: 42117,
                        allowGuestsToAddTracks = preferences[TogetherAllowGuestsToAddTracksKey] ?: true,
                        allowGuestsToControlPlayback = preferences[TogetherAllowGuestsToControlPlaybackKey] ?: false,
                        requireHostApprovalToJoin = preferences[TogetherRequireHostApprovalToJoinKey] ?: false,
                        lastJoinLink = preferences[TogetherLastJoinLinkKey] ?: "",
                        welcomeShown = preferences[TogetherWelcomeShownKey] ?: false,
                        onlineServersRaw = preferences[TogetherOnlineServersKey] ?: "",
                    )
                }.distinctUntilChanged()

        @OptIn(ExperimentalCoroutinesApi::class)
        val sessionState: Flow<TogetherSessionState> =
            serviceFlow.flatMapLatest { service ->
                service?.togetherSessionState ?: flowOf(TogetherSessionState.Idle)
            }

        fun attachService(service: MusicService?) {
            serviceFlow.value = service
        }

        suspend fun setDisplayName(displayName: String) {
            context.dataStore.edit { preferences ->
                preferences[TogetherDisplayNameKey] = displayName
            }
        }

        suspend fun setPort(port: Int) {
            context.dataStore.edit { preferences ->
                preferences[TogetherDefaultPortKey] = port
            }
        }

        suspend fun setAllowGuestsToAddTracks(value: Boolean) {
            context.dataStore.edit { preferences ->
                preferences[TogetherAllowGuestsToAddTracksKey] = value
            }
        }

        suspend fun setAllowGuestsToControlPlayback(value: Boolean) {
            context.dataStore.edit { preferences ->
                preferences[TogetherAllowGuestsToControlPlaybackKey] = value
            }
        }

        suspend fun setRequireHostApprovalToJoin(value: Boolean) {
            context.dataStore.edit { preferences ->
                preferences[TogetherRequireHostApprovalToJoinKey] = value
            }
        }

        suspend fun setLastJoinLink(value: String) {
            context.dataStore.edit { preferences ->
                preferences[TogetherLastJoinLinkKey] = value
            }
        }

        suspend fun setWelcomeShown(value: Boolean) {
            context.dataStore.edit { preferences ->
                preferences[TogetherWelcomeShownKey] = value
            }
        }

        suspend fun setOnlineServers(raw: String) {
            context.dataStore.edit { preferences ->
                preferences[TogetherOnlineServersKey] = raw
            }
        }

        fun startSession(
            mode: MusicTogetherConnectionMode,
            displayName: String,
            port: Int,
            settings: TogetherRoomSettings,
        ) {
            val service = serviceFlow.value ?: return
            when (mode) {
                MusicTogetherConnectionMode.LAN -> {
                    service.startTogetherHost(
                        port = port,
                        displayName = displayName,
                        settings = settings,
                    )
                }

                MusicTogetherConnectionMode.ONLINE -> {
                    service.startTogetherOnlineHost(
                        displayName = displayName,
                        settings = settings,
                    )
                }
            }
        }

        fun joinSession(
            mode: MusicTogetherConnectionMode,
            rawInput: String,
            displayName: String,
        ) {
            val service = serviceFlow.value ?: return
            when (mode) {
                MusicTogetherConnectionMode.LAN -> service.joinTogether(rawInput, displayName)
                MusicTogetherConnectionMode.ONLINE -> service.joinTogetherOnline(rawInput, displayName)
            }
        }

        fun leaveSession() {
            serviceFlow.value?.leaveTogether()
        }

        fun updateSettings(settings: TogetherRoomSettings) {
            serviceFlow.value?.updateTogetherSettings(settings)
        }

        fun approveParticipant(
            participantId: String,
            approved: Boolean,
        ) {
            serviceFlow.value?.approveTogetherParticipant(participantId, approved)
        }

        fun kickParticipant(participantId: String) {
            serviceFlow.value?.kickTogetherParticipant(participantId)
        }

        fun banParticipant(participantId: String) {
            serviceFlow.value?.banTogetherParticipant(participantId)
        }

        fun transferHostOwnership(participantId: String) {
            serviceFlow.value?.transferTogetherHostOwnership(participantId)
        }

        fun setOpenChatThread(threadId: String?) {
            chatManager.setOpenThread(threadId)
        }

        fun setInboxPollingActive(active: Boolean) {
            chatManager.setInboxPollingActive(active)
        }

        fun syncChatInbox() {
            chatManager.syncInboxNow()
        }

        fun resolveChatPeerThreadId(
            participantId: String,
            isHostParticipant: Boolean,
        ): String? =
            chatManager.resolvePeerThreadId(
                participantId = participantId,
                isHostParticipant = isHostParticipant,
            )

        fun sendChatMessage(
            threadId: String,
            text: String,
            replyTo: TogetherChatMessageItem? = null,
            sharedTrack: TogetherTrack? = null,
        ): Boolean =
            chatManager.sendTextMessage(
                threadId = threadId,
                text = text,
                replyTo = replyTo,
                sharedTrack = sharedTrack,
            )

        fun shareCurrentTrackInChat(
            threadId: String,
            caption: String = "",
        ): Boolean {
            val service = serviceFlow.value ?: return false
            val track = service.currentTogetherTrackOrNull() ?: return false
            return chatManager.sendTextMessage(
                threadId = threadId,
                text = caption,
                sharedTrack = track,
            )
        }

        fun sendChatReaction(
            threadId: String,
            targetMessageId: String,
            emoji: String,
        ): Boolean =
            chatManager.sendReaction(
                threadId = threadId,
                targetMessageId = targetMessageId,
                emoji = emoji,
            )

        fun sendChatTyping(
            threadId: String,
            isTyping: Boolean,
        ) {
            chatManager.sendTyping(
                threadId = threadId,
                isTyping = isTyping,
            )
        }

        fun sendTogetherInvite(
            peerKey: String,
            hostDisplayName: String,
            customText: String = "",
        ): Boolean {
            val service = serviceFlow.value ?: return false
            val session = service.togetherSessionState.value
            val currentTrack = service.currentTogetherTrackOrNull()
            val now = System.currentTimeMillis()
            val invite =
                when (session) {
                    is TogetherSessionState.HostingOnline ->
                        TogetherChatInvitePayload(
                            mode = "ONLINE",
                            sessionId = session.sessionId,
                            code = session.code,
                            joinLink = null,
                            hostName = hostDisplayName,
                            trackTitle = currentTrack?.title,
                            trackArtists = currentTrack?.artists?.joinToString(", ")?.takeIf { it.isNotBlank() },
                            createdAtMs = now,
                            expiresAtMs = now + 24 * 60 * 60 * 1000L,
                        )
                    is TogetherSessionState.Hosting ->
                        TogetherChatInvitePayload(
                            mode = "LAN",
                            sessionId = session.sessionId,
                            code = null,
                            joinLink = session.joinLink,
                            hostName = hostDisplayName,
                            trackTitle = currentTrack?.title,
                            trackArtists = currentTrack?.artists?.joinToString(", ")?.takeIf { it.isNotBlank() },
                            createdAtMs = now,
                            expiresAtMs = now + 24 * 60 * 60 * 1000L,
                        )
                    else -> return false
                }
            return chatManager.sendTogetherInvite(
                peerKey = peerKey,
                invite = invite,
                customText = customText,
            )
        }

        fun joinFromInvite(
            invite: TogetherChatInvitePayload,
            displayName: String,
        ): Boolean {
            val service = serviceFlow.value ?: return false
            return when {
                invite.mode.equals("ONLINE", ignoreCase = true) && !invite.code.isNullOrBlank() -> {
                    service.joinTogetherOnline(invite.code, displayName)
                    true
                }
                !invite.joinLink.isNullOrBlank() -> {
                    service.joinTogether(invite.joinLink, displayName)
                    true
                }
                !invite.code.isNullOrBlank() -> {
                    service.joinTogetherOnline(invite.code, displayName)
                    true
                }
                else -> false
            }
        }

        fun updateContactPriorityAndRelation(
            peerKey: String,
            relation: TogetherChatRelation,
            customRelationLabel: String?,
            customNickname: String?,
            priorityRank: Int,
            isPinned: Boolean,
        ) {
            chatManager.updateContactPriorityAndRelation(
                peerKey = peerKey,
                relation = relation,
                customRelationLabel = customRelationLabel,
                customNickname = customNickname,
                priorityRank = priorityRank,
                isPinned = isPinned,
            )
        }

        fun updateGlobalWallpaper(
            type: TogetherChatWallpaperType,
            value: String,
            dim: Float? = null,
            blur: Float? = null,
        ) {
            chatManager.updateGlobalWallpaper(type, value, dim, blur)
        }

        fun updateWallpaperSliders(
            dim: Float,
            blur: Float,
        ) {
            chatManager.updateWallpaperSliders(dim, blur)
        }

        fun setCustomWallpaperFromUri(
            uri: Uri,
            targetThreadId: String? = null,
        ) {
            chatManager.setCustomWallpaperFromUri(uri, targetThreadId)
        }

        fun setThreadCustomWallpaperPath(
            threadId: String,
            path: String?,
        ) {
            chatManager.setThreadCustomWallpaperPath(threadId, path)
        }

        fun updateChatPreference(
            saveHistory: Boolean? = null,
            showTyping: Boolean? = null,
            bubbleStyle: TogetherChatBubbleStyle? = null,
            soundAlerts: Boolean? = null,
        ) {
            chatManager.updateChatPreference(saveHistory, showTyping, bubbleStyle, soundAlerts)
        }

        fun clearThreadHistory(threadId: String) {
            chatManager.clearThreadHistory(threadId)
        }

        fun clearAllChatHistory() {
            chatManager.clearAllChatHistory()
        }

        fun playOrRequestSharedTrack(track: TogetherTrack) {
            serviceFlow.value?.playOrRequestSharedTrackInTogether(track)
        }
    }
