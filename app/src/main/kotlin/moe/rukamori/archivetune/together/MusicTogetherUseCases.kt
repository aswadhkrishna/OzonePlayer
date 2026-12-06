/*
 * YumaPlayer (2026) | Modified work by MuwMix
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import moe.rukamori.archivetune.playback.MusicService
import moe.rukamori.archivetune.together.db.TogetherChatRelation
import javax.inject.Inject

class AttachMusicTogetherServiceUseCase
    @Inject
    constructor(
        private val repository: MusicTogetherRepository,
    ) {
        operator fun invoke(service: MusicService?) {
            repository.attachService(service)
        }
    }

class ObserveMusicTogetherStateUseCase
    @Inject
    constructor(
        private val repository: MusicTogetherRepository,
    ) {
        operator fun invoke(): Flow<MusicTogetherSnapshot> =
            combine(repository.preferences, repository.sessionState) { preferences, sessionState ->
                MusicTogetherSnapshot(
                    preferences = preferences,
                    sessionState = sessionState,
                )
            }
    }

class UpdateMusicTogetherPreferencesUseCase
    @Inject
    constructor(
        private val repository: MusicTogetherRepository,
    ) {
        suspend fun setDisplayName(displayName: String) {
            repository.setDisplayName(displayName)
        }

        suspend fun setPort(port: Int) {
            repository.setPort(port)
        }

        suspend fun setAllowGuestsToAddTracks(value: Boolean) {
            repository.setAllowGuestsToAddTracks(value)
        }

        suspend fun setAllowGuestsToControlPlayback(value: Boolean) {
            repository.setAllowGuestsToControlPlayback(value)
        }

        suspend fun setRequireHostApprovalToJoin(value: Boolean) {
            repository.setRequireHostApprovalToJoin(value)
        }

        suspend fun setLastJoinLink(value: String) {
            repository.setLastJoinLink(value)
        }

        suspend fun setWelcomeShown(value: Boolean) {
            repository.setWelcomeShown(value)
        }

        suspend fun setOnlineServers(raw: String) {
            repository.setOnlineServers(raw)
        }
    }

class MusicTogetherSessionActionsUseCase
    @Inject
    constructor(
        private val repository: MusicTogetherRepository,
    ) {
        fun startSession(
            mode: MusicTogetherConnectionMode,
            displayName: String,
            port: Int,
            settings: TogetherRoomSettings,
        ) {
            repository.startSession(
                mode = mode,
                displayName = displayName,
                port = port,
                settings = settings,
            )
        }

        fun joinSession(
            mode: MusicTogetherConnectionMode,
            rawInput: String,
            displayName: String,
        ) {
            repository.joinSession(
                mode = mode,
                rawInput = rawInput,
                displayName = displayName,
            )
        }

        fun leaveSession() {
            repository.leaveSession()
        }

        fun updateSettings(settings: TogetherRoomSettings) {
            repository.updateSettings(settings)
        }

        fun approveParticipant(
            participantId: String,
            approved: Boolean,
        ) {
            repository.approveParticipant(participantId, approved)
        }

        fun kickParticipant(participantId: String) {
            repository.kickParticipant(participantId)
        }

        fun banParticipant(participantId: String) {
            repository.banParticipant(participantId)
        }

        fun transferHostOwnership(participantId: String) {
            repository.transferHostOwnership(participantId)
        }

        fun observeChatState(): StateFlow<TogetherChatState> = repository.chatState

        fun setOpenChatThread(threadId: String?) {
            repository.setOpenChatThread(threadId)
        }

        fun setInboxPollingActive(active: Boolean) {
            repository.setInboxPollingActive(active)
        }

        fun syncChatInbox() {
            repository.syncChatInbox()
        }

        fun resolveChatPeerThreadId(
            participantId: String,
            isHostParticipant: Boolean,
        ): String? = repository.resolveChatPeerThreadId(participantId, isHostParticipant)

        fun sendChatMessage(
            threadId: String,
            text: String,
            replyTo: TogetherChatMessageItem? = null,
            sharedTrack: TogetherTrack? = null,
        ): Boolean = repository.sendChatMessage(threadId, text, replyTo, sharedTrack)

        fun shareCurrentTrackInChat(
            threadId: String,
            caption: String = "",
        ): Boolean = repository.shareCurrentTrackInChat(threadId, caption)

        fun sendChatReaction(
            threadId: String,
            targetMessageId: String,
            emoji: String,
        ): Boolean = repository.sendChatReaction(threadId, targetMessageId, emoji)

        fun sendChatTyping(
            threadId: String,
            isTyping: Boolean,
        ) {
            repository.sendChatTyping(threadId, isTyping)
        }

        fun sendTogetherInvite(
            peerKey: String,
            hostDisplayName: String,
            customText: String = "",
        ): Boolean = repository.sendTogetherInvite(peerKey, hostDisplayName, customText)

        fun joinFromInvite(
            invite: TogetherChatInvitePayload,
            displayName: String,
        ): Boolean = repository.joinFromInvite(invite, displayName)

        fun updateContactPriorityAndRelation(
            peerKey: String,
            relation: TogetherChatRelation,
            customRelationLabel: String?,
            customNickname: String?,
            priorityRank: Int,
            isPinned: Boolean,
        ) {
            repository.updateContactPriorityAndRelation(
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
            repository.updateGlobalWallpaper(type, value, dim, blur)
        }

        fun updateWallpaperSliders(
            dim: Float,
            blur: Float,
        ) {
            repository.updateWallpaperSliders(dim, blur)
        }

        fun setCustomWallpaperFromUri(
            uri: Uri,
            targetThreadId: String? = null,
        ) {
            repository.setCustomWallpaperFromUri(uri, targetThreadId)
        }

        fun setThreadCustomWallpaperPath(
            threadId: String,
            path: String?,
        ) {
            repository.setThreadCustomWallpaperPath(threadId, path)
        }

        fun updateChatPreference(
            saveHistory: Boolean? = null,
            showTyping: Boolean? = null,
            bubbleStyle: TogetherChatBubbleStyle? = null,
            soundAlerts: Boolean? = null,
        ) {
            repository.updateChatPreference(saveHistory, showTyping, bubbleStyle, soundAlerts)
        }

        fun clearThreadHistory(threadId: String) {
            repository.clearThreadHistory(threadId)
        }

        fun clearAllChatHistory() {
            repository.clearAllChatHistory()
        }

        fun playOrRequestSharedTrack(track: TogetherTrack) {
            repository.playOrRequestSharedTrack(track)
        }
    }
