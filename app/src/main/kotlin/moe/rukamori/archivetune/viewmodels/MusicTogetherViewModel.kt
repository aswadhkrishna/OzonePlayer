/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.viewmodels

import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.playback.MusicService
import moe.rukamori.archivetune.together.AttachMusicTogetherServiceUseCase
import moe.rukamori.archivetune.together.DiscoveredLanRoom
import moe.rukamori.archivetune.together.JoinInputKind
import moe.rukamori.archivetune.together.LanRoomDiscoveryManager
import moe.rukamori.archivetune.together.MusicTogetherConnectionMode
import moe.rukamori.archivetune.together.MusicTogetherPreferences
import moe.rukamori.archivetune.together.MusicTogetherSessionActionsUseCase
import moe.rukamori.archivetune.together.MusicTogetherSnapshot
import moe.rukamori.archivetune.together.ObserveMusicTogetherStateUseCase
import moe.rukamori.archivetune.together.TogetherChatBubbleStyle
import moe.rukamori.archivetune.together.TogetherChatInvitePayload
import moe.rukamori.archivetune.together.TogetherChatMessageItem
import moe.rukamori.archivetune.together.TogetherChatState
import moe.rukamori.archivetune.together.TogetherChatWallpaperType
import moe.rukamori.archivetune.together.TogetherHubHelpers
import moe.rukamori.archivetune.together.TogetherLink
import moe.rukamori.archivetune.together.TogetherRole
import moe.rukamori.archivetune.together.TogetherRoomSettings
import moe.rukamori.archivetune.together.TogetherRoomState
import moe.rukamori.archivetune.together.TogetherSessionState
import moe.rukamori.archivetune.together.TogetherTrack
import moe.rukamori.archivetune.together.UpdateMusicTogetherPreferencesUseCase
import moe.rukamori.archivetune.together.db.TogetherChatRelation
import moe.rukamori.archivetune.together.isConnectedToSession
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

sealed interface MusicTogetherScreenState {
    data object Loading : MusicTogetherScreenState

    data class Success(
        val model: MusicTogetherUiModel,
    ) : MusicTogetherScreenState

    data object Empty : MusicTogetherScreenState

    data class Error(
        @StringRes val messageResId: Int,
    ) : MusicTogetherScreenState
}

@Immutable
data class MusicTogetherUiModel(
    val showWelcomeDialog: Boolean,
    val welcomeDontShowAgain: Boolean,
    val dialog: MusicTogetherDialogUiState,
    val status: MusicTogetherStatusUiModel,
    val sessionShare: MusicTogetherSessionShareUiModel?,
    val playback: MusicTogetherPlaybackUiModel,
    val host: MusicTogetherHostUiModel,
    val join: MusicTogetherJoinUiModel,
    val participants: MusicTogetherParticipantUiModels,
    val activityLog: MusicTogetherActivityLogUiModels,
)

@Immutable
sealed interface MusicTogetherDialogUiState {
    data object None : MusicTogetherDialogUiState

    data class DisplayName(
        val initialValue: String,
    ) : MusicTogetherDialogUiState

    data class Port(
        val initialValue: String,
    ) : MusicTogetherDialogUiState

    data class Join(
        val initialValue: String,
        @StringRes val placeholderResId: Int,
        val onlineMode: Boolean,
    ) : MusicTogetherDialogUiState

    data class KickParticipant(
        val participantId: String,
        val participantName: String,
    ) : MusicTogetherDialogUiState

    data class BanParticipant(
        val participantId: String,
        val participantName: String,
    ) : MusicTogetherDialogUiState

    data class TransferHost(
        val participantId: String,
        val participantName: String,
    ) : MusicTogetherDialogUiState
}

@Immutable
data class MusicTogetherStatusUiModel(
    @StringRes val titleResId: Int,
    @StringRes val stateLabelResId: Int,
    val errorMessage: String?,
    @DrawableRes val iconResId: Int,
    val active: Boolean,
    val error: Boolean,
    val waitingApproval: Boolean,
    val canLeave: Boolean,
)

@Immutable
data class MusicTogetherSessionShareUiModel(
    @StringRes val labelResId: Int,
    val value: String,
    val maxLines: Int,
    val isOnline: Boolean = false,
    val shortCode: String = "",
)

@Immutable
data class MusicTogetherPlaybackUiModel(
    val title: String?,
    val artists: String?,
    val thumbnailUrl: String? = null,
    val isPlaying: Boolean = false,
    @StringRes val playbackStateResId: Int,
    val queueSize: Int,
    val currentIndexLabel: String?,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    val repeatLabel: String = TogetherHubHelpers.formatRepeatLabel(repeatMode),
)

@Immutable
data class MusicTogetherHostUiModel(
    val onlineMode: Boolean,
    val displayName: String,
    val port: Int,
    val allowGuestsToAddTracks: Boolean,
    val allowGuestsToControlPlayback: Boolean,
    val requireHostApprovalToJoin: Boolean,
    val visible: Boolean,
    val startEnabled: Boolean,
    val loading: Boolean,
)

@Immutable
data class MusicTogetherJoinUiModel(
    val onlineMode: Boolean,
    val input: String,
    @StringRes val hintResId: Int,
    val canJoin: Boolean,
    val disabled: Boolean,
    val joined: Boolean,
    val waitingApproval: Boolean,
    val joining: Boolean,
)

@Immutable
data class MusicTogetherParticipantUiModels(
    private val values: List<MusicTogetherParticipantUiModel>,
) {
    val size: Int get() = values.size
    val isEmpty: Boolean get() = values.isEmpty()

    operator fun get(index: Int): MusicTogetherParticipantUiModel = values[index]
}

@Immutable
data class MusicTogetherParticipantUiModel(
    val id: String,
    val name: String,
    val host: Boolean,
    val pending: Boolean,
    val connected: Boolean,
    val showApproveActions: Boolean,
    val showModerationActions: Boolean,
    val showTransferHostAction: Boolean,
    val showDmAction: Boolean = false,
)

@Immutable
data class MusicTogetherActivityLogUiModels(
    private val values: List<MusicTogetherActivityLogItemUiModel>,
) {
    val size: Int get() = values.size
    val isEmpty: Boolean get() = values.isEmpty()

    operator fun get(index: Int): MusicTogetherActivityLogItemUiModel = values[index]
}

@Immutable
data class MusicTogetherActivityLogItemUiModel(
    val id: Long,
    @DrawableRes val iconResId: Int,
    @StringRes val messageResId: Int,
    val args: List<String>,
    val timestamp: String,
)

sealed interface MusicTogetherEffect {
    data class CopyText(
        @StringRes val labelResId: Int,
        val value: String,
    ) : MusicTogetherEffect

    data class ShareText(
        val value: String,
    ) : MusicTogetherEffect

    data class ToastMessage(
        @StringRes val messageResId: Int,
    ) : MusicTogetherEffect
}

@HiltViewModel
class MusicTogetherViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        observeMusicTogetherState: ObserveMusicTogetherStateUseCase,
        private val attachMusicTogetherService: AttachMusicTogetherServiceUseCase,
        private val updatePreferences: UpdateMusicTogetherPreferencesUseCase,
        private val sessionActions: MusicTogetherSessionActionsUseCase,
    ) : ViewModel() {
        private val hostModeOnline = MutableStateFlow(true)
        private val joinModeOnline = MutableStateFlow(true)
        private val lanDiscoveryManager = LanRoomDiscoveryManager(context)
        private val joinDraft = MutableStateFlow("")
        private var joinDraftSeeded = false
        private val dialog = MutableStateFlow<MusicTogetherDialogUiState>(MusicTogetherDialogUiState.None)
        private val welcomeDismissedThisSession = MutableStateFlow(false)
        private val welcomeDontShowAgain = MutableStateFlow(true)
        private val activityLog = MutableStateFlow(MusicTogetherActivityLogUiModels(emptyList()))
        private val chatOverlayVisible = MutableStateFlow(false)
        private val activeChatThreadId = MutableStateFlow(TogetherChatState.RoomThreadId)
        private val effectsFlow = MutableSharedFlow<MusicTogetherEffect>(extraBufferCapacity = 8)
        val effects = effectsFlow.asSharedFlow()

        val chatState: StateFlow<TogetherChatState> =
            sessionActions
                .observeChatState()
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = TogetherChatState(),
                )

        val isChatOpen: StateFlow<Boolean> = chatOverlayVisible
        val currentChatThreadId: StateFlow<String> = activeChatThreadId
        val discoveredLanRooms: StateFlow<List<DiscoveredLanRoom>> = lanDiscoveryManager.discoveredRooms
        val isLanScanning: StateFlow<Boolean> = lanDiscoveryManager.isScanning
        val joinDraftInput: StateFlow<String> = joinDraft

        private val logItems = ArrayDeque<MusicTogetherActivityLogItemUiModel>()
        private var nextLogId = 0L
        private var lastSessionId: String? = null
        private var lastRoomState: TogetherRoomState? = null
        private var lastStateWasError = false

        private data class StateInputs(
            val snapshot: MusicTogetherSnapshot,
            val hostOnline: Boolean,
            val joinOnline: Boolean,
            val dialogState: MusicTogetherDialogUiState,
            val welcomeDismissed: Boolean,
        )

        private val snapshots =
            observeMusicTogetherState()
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    emit(
                        MusicTogetherSnapshot(
                            preferences =
                                MusicTogetherPreferences(
                                    displayName = "",
                                    port = 42117,
                                    allowGuestsToAddTracks = true,
                                    allowGuestsToControlPlayback = false,
                                    requireHostApprovalToJoin = true,
                                    lastJoinLink = "",
                                    welcomeShown = false,
                                ),
                            sessionState = TogetherSessionState.Error(message = throwable.message.orEmpty()),
                        ),
                    )
                }

        val state: StateFlow<MusicTogetherScreenState> =
            combine(
                snapshots,
                hostModeOnline,
                joinModeOnline,
                dialog,
                welcomeDismissedThisSession,
            ) { snapshot, hostOnline, joinOnline, dialogState, welcomeDismissed ->
                StateInputs(
                    snapshot = snapshot,
                    hostOnline = hostOnline,
                    joinOnline = joinOnline,
                    dialogState = dialogState,
                    welcomeDismissed = welcomeDismissed,
                )
            }.let { inputs ->
                combine(inputs, welcomeDontShowAgain, activityLog) { stateInputs, dontShowAgain, log ->
                    val screenState: MusicTogetherScreenState =
                        MusicTogetherScreenState.Success(
                            stateInputs.snapshot.toUiModel(
                                hostOnline = stateInputs.hostOnline,
                                joinOnline = stateInputs.joinOnline,
                                dialogState = stateInputs.dialogState,
                                welcomeDismissed = stateInputs.welcomeDismissed,
                                dontShowAgain = dontShowAgain,
                                log = log,
                            ),
                        )
                    screenState
                }
            }.catch { throwable ->
                if (throwable is CancellationException) throw throwable
                emit(MusicTogetherScreenState.Error(R.string.error_unknown))
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = MusicTogetherScreenState.Loading,
            )

        init {
            viewModelScope.launch {
                snapshots
                    .map { it.sessionState }
                    .distinctUntilChanged()
                    .collect { sessionState ->
                        if (sessionState.isConnectedToSession) {
                            lanDiscoveryManager.stopScanning()
                        }
                        updateActivityLog(sessionState)
                    }
            }
            viewModelScope.launch {
                snapshots
                    .map { it.preferences.lastJoinLink }
                    .distinctUntilChanged()
                    .collect { saved ->
                        if (!joinDraftSeeded) {
                            joinDraftSeeded = true
                            if (joinDraft.value.isEmpty() && saved.isNotBlank()) {
                                joinDraft.value = saved
                            }
                        }
                    }
            }
        }

        override fun onCleared() {
            lanDiscoveryManager.release()
            super.onCleared()
        }

        fun startLanScan() {
            lanDiscoveryManager.startScanning()
        }

        fun stopLanScan() {
            lanDiscoveryManager.stopScanning()
        }

        fun toggleLanScan() {
            if (lanDiscoveryManager.isScanning.value) {
                lanDiscoveryManager.stopScanning()
            } else {
                lanDiscoveryManager.startScanning()
            }
        }

        fun connectToDiscoveredRoom(room: DiscoveredLanRoom) {
            val model = successModel() ?: return
            if (model.join.disabled || model.join.joining || model.join.joined || model.join.waitingApproval) return
            lanDiscoveryManager.stopScanning()
            val deepLink = room.toDeepLink()
            joinDraft.value = deepLink
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setLastJoinLink(deepLink)
            }
            sessionActions.joinSession(
                mode = MusicTogetherConnectionMode.LAN,
                rawInput = deepLink,
                displayName = TogetherHubHelpers.sanitizeDisplayName(model.host.displayName),
            )
        }

        fun updateJoinDraft(value: String) {
            joinDraft.value = value
            val parsed = TogetherHubHelpers.parseJoinInput(value)
            if (parsed.mode != null) {
                joinModeOnline.value = parsed.mode == MusicTogetherConnectionMode.ONLINE
            }
        }

        fun attachService(service: MusicService?) {
            attachMusicTogetherService(service)
        }

        fun setWelcomeDontShowAgain(value: Boolean) {
            welcomeDontShowAgain.value = value
        }

        fun dismissWelcomeDialog() {
            welcomeDismissedThisSession.value = true
        }

        fun confirmWelcomeDialog() {
            val dontShowAgain = welcomeDontShowAgain.value
            welcomeDismissedThisSession.value = true
            if (dontShowAgain) {
                viewModelScope.launch(Dispatchers.IO) {
                    updatePreferences.setWelcomeShown(true)
                }
            }
        }

        fun openDisplayNameDialog() {
            val model = successModel() ?: return
            dialog.value = MusicTogetherDialogUiState.DisplayName(model.host.displayName)
        }

        fun submitDisplayName(value: String) {
            val trimmed = TogetherHubHelpers.sanitizeDisplayName(value)
            if (value.trim().isBlank()) return
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setDisplayName(trimmed)
            }
        }

        fun openPortDialog() {
            val model = successModel() ?: return
            dialog.value = MusicTogetherDialogUiState.Port(model.host.port.toString())
        }

        fun submitPort(value: String) {
            val port = value.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setPort(port)
            }
        }

        fun openJoinDialog() {
            val model = successModel() ?: return
            if (model.join.disabled || model.join.joining || model.join.joined || model.join.waitingApproval) return
            dialog.value =
                MusicTogetherDialogUiState.Join(
                    initialValue = model.join.input,
                    placeholderResId = model.join.hintResId,
                    onlineMode = model.join.onlineMode,
                )
        }

        fun submitJoinInput(value: String) {
            val model = successModel() ?: return
            val parsed = TogetherHubHelpers.parseJoinInput(value)
            if (parsed.kind == JoinInputKind.EMPTY) return
            val targetMode = parsed.mode ?: return
            if (parsed.kind == JoinInputKind.LAN_HOST_PORT) {
                effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.together_lan_use_radar_or_link))
                return
            }
            lanDiscoveryManager.stopScanning()
            joinDraft.value = parsed.normalized
            joinModeOnline.value = targetMode == MusicTogetherConnectionMode.ONLINE
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setLastJoinLink(parsed.normalized)
            }
            sessionActions.joinSession(
                mode = targetMode,
                rawInput = parsed.normalized,
                displayName = TogetherHubHelpers.sanitizeDisplayName(model.host.displayName),
            )
        }

        fun dismissDialog() {
            dialog.value = MusicTogetherDialogUiState.None
        }

        fun setHostModeOnline(value: Boolean) {
            hostModeOnline.value = value
        }

        fun setJoinModeOnline(value: Boolean) {
            val model = successModel()
            if (model?.join?.disabled == true) return
            joinModeOnline.value = value
        }

        fun setAllowGuestsToAddTracks(value: Boolean) {
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setAllowGuestsToAddTracks(value)
            }
            pushSettingsToActiveSession(addTracks = value)
        }

        fun setAllowGuestsToControlPlayback(value: Boolean) {
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setAllowGuestsToControlPlayback(value)
            }
            pushSettingsToActiveSession(controlPlayback = value)
        }

        fun setRequireHostApprovalToJoin(value: Boolean) {
            viewModelScope.launch(Dispatchers.IO) {
                updatePreferences.setRequireHostApprovalToJoin(value)
            }
            pushSettingsToActiveSession(approval = value)
        }

        fun startSession() {
            val model = successModel() ?: return
            if (!model.host.startEnabled) return
            lanDiscoveryManager.stopScanning()
            sessionActions.startSession(
                mode = if (model.host.onlineMode) MusicTogetherConnectionMode.ONLINE else MusicTogetherConnectionMode.LAN,
                displayName = TogetherHubHelpers.sanitizeDisplayName(model.host.displayName),
                port = model.host.port,
                settings =
                    TogetherRoomSettings(
                        allowGuestsToAddTracks = model.host.allowGuestsToAddTracks,
                        allowGuestsToControlPlayback = model.host.allowGuestsToControlPlayback,
                        requireHostApprovalToJoin = model.host.requireHostApprovalToJoin,
                    ),
            )
        }

        fun joinSession() {
            val model = successModel() ?: return
            val candidate = joinDraft.value.ifBlank { model.join.input }
            val parsed = TogetherHubHelpers.parseJoinInput(candidate)
            if (!parsed.isReadyToJoin && parsed.kind != JoinInputKind.LAN_HOST_PORT) return
            if (model.join.disabled || model.join.joining || model.join.joined || model.join.waitingApproval) return
            submitJoinInput(candidate)
        }

        fun leaveSession() {
            sessionActions.leaveSession()
        }

        fun copySessionValue(
            @StringRes labelResId: Int,
            value: String,
        ) {
            effectsFlow.tryEmit(MusicTogetherEffect.CopyText(labelResId = labelResId, value = value))
            effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.copied))
        }

        fun shareSessionValue(value: String) {
            effectsFlow.tryEmit(MusicTogetherEffect.ShareText(value))
        }

        fun approveParticipant(participantId: String) {
            sessionActions.approveParticipant(participantId, approved = true)
        }

        fun rejectParticipant(participantId: String) {
            sessionActions.approveParticipant(participantId, approved = false)
        }

        fun requestTransferHost(participantId: String) {
            val participant = successModel()?.participants?.find(participantId) ?: return
            dialog.value = MusicTogetherDialogUiState.TransferHost(participant.id, participant.name)
        }

        fun requestKickParticipant(participantId: String) {
            val participant = successModel()?.participants?.find(participantId) ?: return
            dialog.value = MusicTogetherDialogUiState.KickParticipant(participant.id, participant.name)
        }

        fun requestBanParticipant(participantId: String) {
            val participant = successModel()?.participants?.find(participantId) ?: return
            dialog.value = MusicTogetherDialogUiState.BanParticipant(participant.id, participant.name)
        }

        fun confirmTransferHost(participantId: String) {
            dismissDialog()
            sessionActions.transferHostOwnership(participantId)
        }

        fun confirmKickParticipant(participantId: String) {
            dismissDialog()
            sessionActions.kickParticipant(participantId)
        }

        fun confirmBanParticipant(participantId: String) {
            dismissDialog()
            sessionActions.banParticipant(participantId)
        }

        fun openChat(threadId: String = TogetherChatState.RoomThreadId) {
            activeChatThreadId.value = threadId
            chatOverlayVisible.value = true
            sessionActions.setOpenChatThread(threadId)
            sessionActions.syncChatInbox()
        }

        fun setInboxPollingActive(active: Boolean) {
            sessionActions.setInboxPollingActive(active)
        }

        fun syncChatInbox() {
            sessionActions.syncChatInbox()
        }

        fun selectChatThread(threadId: String) {
            activeChatThreadId.value = threadId
            if (chatOverlayVisible.value) {
                sessionActions.setOpenChatThread(threadId)
            }
        }

        fun closeChat() {
            chatOverlayVisible.value = false
            sessionActions.setOpenChatThread(null)
        }

        fun openDmWithParticipant(
            participantId: String,
            isHostParticipant: Boolean,
        ) {
            val resolvedThread =
                sessionActions.resolveChatPeerThreadId(
                    participantId = participantId,
                    isHostParticipant = isHostParticipant,
                ) ?: TogetherChatState.RoomThreadId
            openChat(resolvedThread)
        }

        fun sendChatMessage(
            threadId: String,
            text: String,
            replyTo: TogetherChatMessageItem? = null,
        ): Boolean = sessionActions.sendChatMessage(threadId = threadId, text = text, replyTo = replyTo)

        fun shareCurrentTrackInChat(threadId: String) {
            val shared = sessionActions.shareCurrentTrackInChat(threadId = threadId)
            if (!shared) {
                effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.together_chat_nothing_playing))
            }
        }

        fun toggleChatReaction(
            threadId: String,
            targetMessageId: String,
            emoji: String,
        ) {
            sessionActions.sendChatReaction(
                threadId = threadId,
                targetMessageId = targetMessageId,
                emoji = emoji,
            )
        }

        fun sendChatTyping(
            threadId: String,
            isTyping: Boolean,
        ) {
            sessionActions.sendChatTyping(threadId = threadId, isTyping = isTyping)
        }

        fun sendTogetherInviteToPeer(
            peerKey: String,
            customText: String = "",
        ): Boolean {
            val hostName = successModel()?.host?.displayName?.takeIf { it.isNotBlank() } ?: "Friend"
            val sent =
                sessionActions.sendTogetherInvite(
                    peerKey = peerKey,
                    hostDisplayName = hostName,
                    customText = customText,
                )
            effectsFlow.tryEmit(
                MusicTogetherEffect.ToastMessage(
                    if (sent) R.string.together_chat_invite_sent else R.string.together_chat_invite_need_host,
                ),
            )
            return sent
        }

        fun joinFromInvite(invite: TogetherChatInvitePayload) {
            val displayName = successModel()?.host?.displayName?.takeIf { it.isNotBlank() } ?: "Guest"
            val ok = sessionActions.joinFromInvite(invite = invite, displayName = displayName)
            if (ok) {
                closeChat()
                effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.together_chat_joining_invite))
            } else {
                effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.invalid_link))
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
            sessionActions.updateContactPriorityAndRelation(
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
            sessionActions.updateGlobalWallpaper(type, value, dim, blur)
        }

        fun updateWallpaperSliders(
            dim: Float,
            blur: Float,
        ) {
            sessionActions.updateWallpaperSliders(dim, blur)
        }

        fun setCustomWallpaperFromUri(
            uri: Uri,
            targetThreadId: String? = null,
        ) {
            sessionActions.setCustomWallpaperFromUri(uri, targetThreadId)
        }

        fun setThreadCustomWallpaperPath(
            threadId: String,
            path: String?,
        ) {
            sessionActions.setThreadCustomWallpaperPath(threadId, path)
        }

        fun updateChatPreference(
            saveHistory: Boolean? = null,
            showTyping: Boolean? = null,
            bubbleStyle: TogetherChatBubbleStyle? = null,
            soundAlerts: Boolean? = null,
        ) {
            sessionActions.updateChatPreference(saveHistory, showTyping, bubbleStyle, soundAlerts)
        }

        fun clearThreadHistory(threadId: String) {
            sessionActions.clearThreadHistory(threadId)
            effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.together_chat_cleared))
        }

        fun clearAllChatHistory() {
            sessionActions.clearAllChatHistory()
            effectsFlow.tryEmit(MusicTogetherEffect.ToastMessage(R.string.together_chat_cleared))
        }

        fun resetChatContactKey(peerKey: String) {
            sessionActions.resetChatContactKey(peerKey)
        }

        fun playSharedTrackInChat(track: TogetherTrack) {
            sessionActions.playOrRequestSharedTrack(track)
        }

        fun copyRawText(
            @StringRes labelResId: Int,
            value: String,
        ) {
            effectsFlow.tryEmit(MusicTogetherEffect.CopyText(labelResId = labelResId, value = value))
        }

        private fun successModel(): MusicTogetherUiModel? = (state.value as? MusicTogetherScreenState.Success)?.model

        private fun pushSettingsToActiveSession(
            addTracks: Boolean? = null,
            controlPlayback: Boolean? = null,
            approval: Boolean? = null,
        ) {
            val model = successModel() ?: return
            if (!model.status.active || !model.host.visible) return
            sessionActions.updateSettings(
                TogetherRoomSettings(
                    allowGuestsToAddTracks = addTracks ?: model.host.allowGuestsToAddTracks,
                    allowGuestsToControlPlayback = controlPlayback ?: model.host.allowGuestsToControlPlayback,
                    requireHostApprovalToJoin = approval ?: model.host.requireHostApprovalToJoin,
                ),
            )
        }

        private fun MusicTogetherSnapshot.toUiModel(
            hostOnline: Boolean,
            joinOnline: Boolean,
            dialogState: MusicTogetherDialogUiState,
            welcomeDismissed: Boolean,
            dontShowAgain: Boolean,
            log: MusicTogetherActivityLogUiModels,
        ): MusicTogetherUiModel {
            val state = sessionState
            val roomState = state.roomStateOrNull()
            val isHosting = state is TogetherSessionState.Hosting || state is TogetherSessionState.HostingOnline
            val isJoining = state is TogetherSessionState.Joining || state is TogetherSessionState.JoiningOnline
            val isHostRole =
                when (state) {
                    is TogetherSessionState.Hosting,
                    is TogetherSessionState.HostingOnline,
                    -> true

                    is TogetherSessionState.Joined -> state.role is TogetherRole.Host

                    else -> false
                }
            val isCreatingSessionLoading =
                when (state) {
                    is TogetherSessionState.Hosting -> state.roomState == null
                    is TogetherSessionState.HostingOnline -> state.roomState == null
                    else -> false
                }
            val isJoinedAsGuest = state is TogetherSessionState.Joined && state.role is TogetherRole.Guest
            val isWaitingApproval =
                state is TogetherSessionState.Joined &&
                    state.role is TogetherRole.Guest &&
                    state.roomState.participants
                        .firstOrNull { it.id == state.selfParticipantId }
                        ?.isPending == true
            val isJoinedAsAcceptedGuest = isJoinedAsGuest && !isWaitingApproval
            val disableJoinUi = isHostRole || isCreatingSessionLoading || isJoinedAsGuest
            val active = state.isConnectedToSession
            val status =
                MusicTogetherStatusUiModel(
                    titleResId = R.string.together_status,
                    stateLabelResId =
                        when (state) {
                            TogetherSessionState.Idle -> {
                                R.string.together_idle
                            }

                            is TogetherSessionState.Hosting,
                            is TogetherSessionState.HostingOnline,
                            -> {
                                R.string.together_hosting
                            }

                            is TogetherSessionState.Joining,
                            is TogetherSessionState.JoiningOnline,
                            -> {
                                R.string.together_joining
                            }

                            is TogetherSessionState.Joined -> {
                                if (isWaitingApproval) R.string.together_waiting_approval else R.string.together_connected
                            }

                            is TogetherSessionState.Error -> {
                                R.string.together_error_state
                            }
                        },
                    errorMessage = (state as? TogetherSessionState.Error)?.message,
                    iconResId = if (state is TogetherSessionState.Error) R.drawable.error else R.drawable.fire,
                    active = active,
                    error = state is TogetherSessionState.Error,
                    waitingApproval = isWaitingApproval,
                    canLeave = active || isJoining,
                )
            val sessionShare =
                when (state) {
                    is TogetherSessionState.Hosting -> {
                        MusicTogetherSessionShareUiModel(
                            labelResId = R.string.session_link,
                            value = state.joinLink,
                            maxLines = 3,
                            isOnline = false,
                            shortCode = TogetherHubHelpers.shortInviteCode(state.joinLink, isOnline = false),
                        )
                    }

                    is TogetherSessionState.HostingOnline -> {
                        MusicTogetherSessionShareUiModel(
                            labelResId = R.string.session_code,
                            value = state.code,
                            maxLines = 2,
                            isOnline = true,
                            shortCode = TogetherHubHelpers.shortInviteCode(state.code, isOnline = true),
                        )
                    }

                    else -> {
                        null
                    }
                }
            val playback = roomState.toPlaybackUiModel()
            val host =
                MusicTogetherHostUiModel(
                    onlineMode = hostOnline,
                    displayName = TogetherHubHelpers.sanitizeDisplayName(preferences.displayName),
                    port = preferences.port,
                    allowGuestsToAddTracks = preferences.allowGuestsToAddTracks,
                    allowGuestsToControlPlayback = preferences.allowGuestsToControlPlayback,
                    requireHostApprovalToJoin = preferences.requireHostApprovalToJoin,
                    visible = !isJoinedAsGuest,
                    startEnabled = !isCreatingSessionLoading && !isJoining && !isHosting && state !is TogetherSessionState.Joined,
                    loading = isCreatingSessionLoading,
                )
            val joinInput = preferences.lastJoinLink
            val parsedJoin = TogetherHubHelpers.parseJoinInput(joinInput)
            val join =
                MusicTogetherJoinUiModel(
                    onlineMode = joinOnline,
                    input = joinInput,
                    hintResId = R.string.together_inline_join_placeholder,
                    canJoin = parsedJoin.isReadyToJoin && !disableJoinUi && !isJoining && !isJoinedAsAcceptedGuest && !isWaitingApproval,
                    disabled = disableJoinUi,
                    joined = isJoinedAsAcceptedGuest,
                    waitingApproval = isWaitingApproval,
                    joining = isJoining,
                )
            val showModerationActions = state is TogetherSessionState.HostingOnline
            val selfId = (state as? TogetherSessionState.Joined)?.selfParticipantId
            val participantModels =
                MusicTogetherParticipantUiModels(
                    roomState
                        ?.participants
                        .orEmpty()
                        .map { participant ->
                            val isSelf =
                                (isHostRole && participant.isHost) ||
                                    (selfId != null && participant.id == selfId)
                            MusicTogetherParticipantUiModel(
                                id = participant.id,
                                name = participant.name,
                                host = participant.isHost,
                                pending = participant.isPending,
                                connected = participant.isConnected,
                                showApproveActions =
                                    isHostRole && showModerationActions && participant.isPending &&
                                        roomState?.settings?.requireHostApprovalToJoin == true,
                                showModerationActions = isHostRole && showModerationActions && !participant.isHost,
                                showTransferHostAction = isHostRole && !participant.isHost && !participant.isPending,
                                showDmAction = !isSelf && !participant.isPending,
                            )
                        },
                )
            return MusicTogetherUiModel(
                showWelcomeDialog = !preferences.welcomeShown && !welcomeDismissed,
                welcomeDontShowAgain = dontShowAgain,
                dialog = dialogState,
                status = status,
                sessionShare = sessionShare,
                playback = playback,
                host = host,
                join = join,
                participants = participantModels,
                activityLog = log,
            )
        }

        private fun TogetherRoomState?.toPlaybackUiModel(): MusicTogetherPlaybackUiModel {
            val track = this?.queue?.getOrNull(currentIndex)
            val repeat = this?.repeatMode ?: 0
            return MusicTogetherPlaybackUiModel(
                title = track?.title,
                artists = track?.artists?.joinToString()?.takeIf { it.isNotBlank() },
                thumbnailUrl = track?.thumbnailUrl,
                isPlaying = this?.isPlaying ?: false,
                playbackStateResId =
                    when {
                        this == null -> R.string.together_playback_empty
                        isPlaying -> R.string.together_playback_playing
                        else -> R.string.together_playback_paused
                    },
                queueSize = this?.queue?.size ?: 0,
                currentIndexLabel =
                    if (this != null && queue.isNotEmpty()) {
                        context.getString(
                            R.string.together_queue_position,
                            currentIndex.coerceAtLeast(0) + 1,
                            queue.size,
                        )
                    } else {
                        null
                    },
                shuffleEnabled = this?.shuffleEnabled ?: false,
                repeatMode = repeat,
                repeatLabel = TogetherHubHelpers.formatRepeatLabel(repeat),
            )
        }

        private suspend fun updateActivityLog(sessionState: TogetherSessionState) {
            withContext(Dispatchers.Default) {
                val sessionId = sessionState.sessionIdOrNull() ?: lastSessionId
                val currentRoomState = sessionState.roomStateOrNull()

                if (sessionState == TogetherSessionState.Idle) {
                    lastSessionId = null
                    lastRoomState = null
                    lastStateWasError = false
                    clearLog()
                    return@withContext
                }

                if (sessionId == null) return@withContext

                if (lastSessionId != sessionId) {
                    lastSessionId = sessionId
                    lastRoomState = null
                    lastStateWasError = false
                    clearLog()
                    addLog(
                        iconResId = R.drawable.fire,
                        messageResId =
                            when (sessionState) {
                                is TogetherSessionState.Joining,
                                is TogetherSessionState.JoiningOnline,
                                -> R.string.together_activity_joining_session

                                else -> R.string.together_activity_session_started
                            },
                        args = emptyList(),
                    )
                }

                if (sessionState is TogetherSessionState.Error && !lastStateWasError) {
                    addLog(
                        iconResId = R.drawable.error,
                        messageResId = R.string.together_activity_error,
                        args = listOf(sessionState.message.ifBlank { "" }),
                    )
                    lastStateWasError = true
                } else if (sessionState !is TogetherSessionState.Error) {
                    lastStateWasError = false
                }

                if (currentRoomState != null) {
                    val previousRoomState = lastRoomState
                    if (previousRoomState != null) {
                        appendRoomStateDiff(previousRoomState, currentRoomState)
                    }
                    lastRoomState = currentRoomState
                }

                activityLog.value = MusicTogetherActivityLogUiModels(logItems.toList())
            }
        }

        private fun appendRoomStateDiff(
            previous: TogetherRoomState,
            current: TogetherRoomState,
        ) {
            val previousParticipants = previous.participants.associateBy { it.id }
            val currentParticipants = current.participants.associateBy { it.id }
            current.participants.forEach { participant ->
                if (previousParticipants[participant.id] == null && !participant.isHost) {
                    addLog(
                        iconResId = R.drawable.person,
                        messageResId =
                            if (participant.isPending) {
                                R.string.together_activity_join_requested
                            } else {
                                R.string.together_participant_joined_notification
                            },
                        args = listOf(participant.name),
                    )
                }
            }
            previous.participants.forEach { participant ->
                if (currentParticipants[participant.id] == null && !participant.isHost) {
                    addLog(
                        iconResId = R.drawable.leave,
                        messageResId = R.string.together_participant_left_notification,
                        args = listOf(participant.name),
                    )
                }
            }

            if (previous.hostId != current.hostId) {
                addLog(
                    iconResId = R.drawable.sync,
                    messageResId = R.string.together_activity_host_transferred,
                    args = listOf(current.actorName(current.hostId)),
                )
            }

            val actor = current.actorName(current.hostId)
            if (previous.isPlaying != current.isPlaying) {
                addLog(
                    iconResId = if (current.isPlaying) R.drawable.play else R.drawable.pause,
                    messageResId = if (current.isPlaying) R.string.together_activity_playback_resumed else R.string.together_activity_playback_paused,
                    args = listOf(actor),
                )
            }

            val previousTrack = previous.queue.getOrNull(previous.currentIndex)
            val currentTrack = current.queue.getOrNull(current.currentIndex)
            if (previousTrack?.id != currentTrack?.id && currentTrack != null) {
                addLog(
                    iconResId = R.drawable.music_note,
                    messageResId = R.string.together_activity_song_changed,
                    args = listOf(actor, currentTrack.title),
                )
            } else if (previous.currentIndex != current.currentIndex && currentTrack != null) {
                addLog(
                    iconResId = R.drawable.skip_next,
                    messageResId = R.string.together_activity_song_skipped,
                    args = listOf(actor, currentTrack.title),
                )
            }

            if (previous.queueHash != current.queueHash || previous.queue.size != current.queue.size) {
                addLog(
                    iconResId = R.drawable.queue_music,
                    messageResId = R.string.together_activity_queue_updated,
                    args = listOf(actor),
                )
            }

            if (previous.shuffleEnabled != current.shuffleEnabled || previous.repeatMode != current.repeatMode) {
                addLog(
                    iconResId = R.drawable.ic_settings,
                    messageResId = R.string.together_activity_playback_state_changed,
                    args = listOf(actor),
                )
            }
        }

        private fun TogetherRoomState.actorName(participantId: String): String =
            participants.firstOrNull { it.id == participantId }?.name
                ?: participants.firstOrNull { it.isHost }?.name
                ?: context.getString(R.string.together_role_host)

        private fun addLog(
            @DrawableRes iconResId: Int,
            @StringRes messageResId: Int,
            args: List<String>,
        ) {
            logItems.addFirst(
                MusicTogetherActivityLogItemUiModel(
                    id = nextLogId++,
                    iconResId = iconResId,
                    messageResId = messageResId,
                    args = args,
                    timestamp = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()),
                ),
            )
            while (logItems.size > MaxActivityLogSize) {
                logItems.removeLast()
            }
        }

        private fun clearLog() {
            logItems.clear()
            activityLog.value = MusicTogetherActivityLogUiModels(emptyList())
        }

        private fun TogetherSessionState.sessionIdOrNull(): String? =
            when (this) {
                is TogetherSessionState.Hosting -> sessionId

                is TogetherSessionState.HostingOnline -> sessionId

                is TogetherSessionState.Joined -> sessionId

                is TogetherSessionState.Joining -> TogetherLink.decode(joinLink)?.sessionId

                is TogetherSessionState.JoiningOnline -> code

                is TogetherSessionState.Error,
                TogetherSessionState.Idle,
                -> null
            }

        private fun TogetherSessionState.roomStateOrNull(): TogetherRoomState? =
            when (this) {
                is TogetherSessionState.Hosting -> roomState
                is TogetherSessionState.HostingOnline -> roomState
                is TogetherSessionState.Joined -> roomState
                else -> null
            }

        private fun MusicTogetherParticipantUiModels.find(participantId: String): MusicTogetherParticipantUiModel? {
            for (index in 0 until size) {
                val participant = get(index)
                if (participant.id == participantId) return participant
            }
            return null
        }

        private companion object {
            const val MaxActivityLogSize = 80
        }
    }
